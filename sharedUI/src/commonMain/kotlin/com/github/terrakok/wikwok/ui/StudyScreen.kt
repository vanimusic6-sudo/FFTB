package com.github.terrakok.wikwok.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.terrakok.wikwok.data.*
import com.github.terrakok.wikwok.settings
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val StudyAccent = Color(0xFFA9C8FF)
private enum class StudyKind { RULE, VISUAL, QUIZ, VIDEO }
private data class StudyCard(val unit: StudyUnit, val kind: StudyKind, val question: Int = 0)

@Composable
internal fun StudyScreen() {
    var session by rememberSaveable { mutableIntStateOf(0) }
    var subjectName by rememberSaveable { mutableStateOf(settings.getString("study_subject", StudySubject.COMPUTING.name)) }
    val subject = StudySubject.entries.firstOrNull { it.name == subjectName } ?: StudySubject.COMPUTING
    val units = remember(subject, session) {
        studyCatalog.filter { it.subject == subject }.sortedByDescending {
            studyPriority(settings.getInt("study_correct_${it.id}", 0), settings.getInt("study_attempts_${it.id}", 0))
        }
    }
    val cards = remember(units) {
        units.flatMap { unit ->
            listOf(StudyCard(unit, StudyKind.RULE), StudyCard(unit, StudyKind.VISUAL)) +
                (if (unit.videoUrl != null) listOf(StudyCard(unit, StudyKind.VIDEO)) else emptyList()) +
                unit.questions.indices.map { StudyCard(unit, StudyKind.QUIZ, it) }
        }
    }
    Column(Modifier.fillMaxSize().background(FeedBlack)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Bottom))
        .padding(top = 62.dp, bottom = 76.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudySubject.entries.forEach { entry ->
                FrostPress({ subjectName = entry.name; settings.putString("study_subject", entry.name) },
                    Modifier.weight(1f).height(43.dp), selected = entry == subject, glass = true,
                    shape = RoundedCornerShape(16.dp)) {
                    Text(entry.ru, color = if (entry == subject) Color.White else Color.White.copy(alpha = .68f),
                        fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        key(subject, session) {
            val pager = rememberPagerState { cards.size }
            val scope = rememberCoroutineScope()
            val uri = LocalUriHandler.current
            Text("${pager.currentPage + 1} / ${cards.size} · короткие уроки",
                color = Color.White.copy(alpha = .55f), fontSize = 12.sp, modifier = Modifier.padding(start = 20.dp, top = 12.dp))
            VerticalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(), key = { index ->
                val card = cards[index]; card.unit.id + card.kind.name + card.question
            }) { index ->
                val card = cards[index]
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(when (card.kind) { StudyKind.RULE -> "ПОНЯТЬ"; StudyKind.VISUAL -> "ПОПРОБОВАТЬ"; StudyKind.QUIZ -> "ПРОВЕРИТЬ СЕБЯ"; StudyKind.VIDEO -> "ВИДЕО" },
                        color = StudyAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                    Text(card.unit.title, color = Color.White, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                    when (card.kind) {
                        StudyKind.RULE -> {
                            Column(Modifier.fillMaxWidth().frost(RoundedCornerShape(24.dp), strong = true).padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text(card.unit.rule, color = StudyAccent, fontSize = 21.sp, lineHeight = 29.sp, fontWeight = FontWeight.SemiBold)
                                Text(card.unit.explanation, color = Color.White.copy(alpha = .88f), fontSize = 17.sp, lineHeight = 25.sp)
                            }
                        }
                        StudyKind.VISUAL -> StudyDiagram(card.unit.visual)
                        StudyKind.QUIZ -> StudyQuiz(card.unit, card.question)
                        StudyKind.VIDEO -> {
                            Text(card.unit.videoTitle.orEmpty(), color = Color.White, fontSize = 19.sp, lineHeight = 26.sp)
                            FrostButton("Смотреть на YouTube", { card.unit.videoUrl?.let { uri.openUri(it) } }, Modifier.fillMaxWidth())
                            Text("Внешний ролик · без автоматического запуска", color = Color.White.copy(alpha = .55f), fontSize = 13.sp)
                        }
                    }
                    FrostButton(if (index + 1 < cards.size) "Дальше" else "Повторить с учётом ошибок", {
                        if (index + 1 < cards.size) scope.launch { pager.animateScrollToPage(index + 1, animationSpec = FrostMotion.settle()) }
                        else session++
                    }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun StudyQuiz(unit: StudyUnit, index: Int) {
    val q = unit.questions[index]
    var selected by rememberSaveable(unit.id, index) { mutableIntStateOf(-1) }
    Text(q.prompt, color = Color.White, fontSize = 19.sp, lineHeight = 26.sp)
    q.options.forEachIndexed { i, answer ->
        val chosen = selected == i
        val tint = when {
            selected >= 0 && i == q.correct -> Color(0xFF85D7B1)
            chosen -> Color(0xFFF2A1A1)
            else -> Color.White
        }
        FrostPress({
            if (selected < 0) {
                selected = i
                val attempts = "study_attempts_${unit.id}"
                val correct = "study_correct_${unit.id}"
                settings.putInt(attempts, settings.getInt(attempts, 0) + 1)
                if (i == q.correct) settings.putInt(correct, settings.getInt(correct, 0) + 1)
            }
        }, Modifier.fillMaxWidth().heightIn(min = 46.dp), selected = chosen, strong = true, shape = RoundedCornerShape(16.dp)) {
            Text(answer, modifier = Modifier.fillMaxWidth().padding(14.dp), color = tint, fontSize = 15.sp)
        }
    }
    AnimatedVisibility(selected >= 0) {
        Text(q.explanation, color = StudyAccent, fontSize = 15.sp, lineHeight = 22.sp)
    }
}

@Composable
private fun StudyDiagram(visual: StudyVisual) {
    when (visual) {
        StudyVisual.BINARY -> {
            var value by rememberSaveable { mutableIntStateOf(5) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(8,4,2,1).forEach { bit ->
                    val on = value and bit != 0
                    FrostPress({ value = value xor bit }, Modifier.weight(1f).height(92.dp), selected = on, strong = true) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (on) "1" else "0", color = if (on) StudyAccent else Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                            Text("вес $bit", color = Color.White.copy(alpha = .65f), fontSize = 12.sp)
                        }
                    }
                }
            }
            Text("Десятичное значение: $value", color = Color.White, fontSize = 21.sp)
            Text("Нажимай на разряды и наблюдай, как меняется сумма.", color = Color.White.copy(alpha = .7f), fontSize = 15.sp)
        }
        StudyVisual.LINE -> {
            var k by rememberSaveable { mutableFloatStateOf(1f) }
            var b by rememberSaveable { mutableFloatStateOf(0f) }
            Text("y = ${k.roundToInt()}x + (${b.roundToInt()})", color = StudyAccent, fontSize = 21.sp)
            Canvas(Modifier.fillMaxWidth().height(175.dp).frost(RoundedCornerShape(18.dp), strong = true).padding(12.dp)) {
                val scale = minOf(size.width, size.height) / 12f
                fun point(x: Float, y: Float) = Offset(center.x + x * scale, center.y - y * scale)
                drawLine(Color.White.copy(alpha = .4f), Offset(0f, center.y), Offset(size.width, center.y), 2f)
                drawLine(Color.White.copy(alpha = .4f), Offset(center.x, 0f), Offset(center.x, size.height), 2f)
                val left = -size.width / (2f * scale)
                val right = -left
                drawLine(StudyAccent, point(left, k * left + b), point(right, k * right + b), 3f)
            }
            Text("Наклон k: ${k.roundToInt()}", color = Color.White)
            Slider(k, { k = it.roundToInt().toFloat() }, valueRange = -3f..3f, steps = 5)
            Text("Сдвиг b: ${b.roundToInt()}", color = Color.White)
            Slider(b, { b = it.roundToInt().toFloat() }, valueRange = -3f..3f, steps = 5)
        }
        StudyVisual.OHM -> {
            var voltage by rememberSaveable { mutableFloatStateOf(6f) }
            var resistance by rememberSaveable { mutableFloatStateOf(3f) }
            val current = voltage / resistance
            Text("Ток: ${(current * 100).roundToInt() / 100f} А", color = StudyAccent, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Canvas(Modifier.fillMaxWidth().height(94.dp).frost(RoundedCornerShape(18.dp), strong = true).padding(14.dp)) {
                drawLine(Color.White.copy(alpha = .35f), Offset(0f, center.y), Offset(size.width, center.y), 3f)
                drawLine(StudyAccent, Offset(0f, center.y), Offset(size.width * (current / 12f).coerceIn(0f, 1f), center.y), 12f)
            }
            Text("Напряжение: ${voltage.roundToInt()} В", color = Color.White)
            Slider(voltage, { voltage = it.roundToInt().toFloat() }, valueRange = 1f..12f, steps = 10)
            Text("Сопротивление: ${resistance.roundToInt()} Ом", color = Color.White)
            Slider(resistance, { resistance = it.roundToInt().toFloat() }, valueRange = 1f..12f, steps = 10)
        }
    }
}
