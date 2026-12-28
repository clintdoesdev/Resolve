package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.data.Aim
import com.novapixelstudios.resolve.design.Bar
import com.novapixelstudios.resolve.design.Bead
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Choices
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.LinkRow
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Look
import com.novapixelstudios.resolve.design.Section
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.DayEnd
import com.novapixelstudios.resolve.planner.GoalRun
import com.novapixelstudios.resolve.planner.GoalRuns
import com.novapixelstudios.resolve.planner.History
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.TargetState
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

private enum class Span(val title: String) { WEEK("Week"), MONTH("Month"), QUARTER("Quarter"), YEAR("Year") }

private fun Span.from(today: LocalDate): LocalDate = when (this) {
    Span.WEEK -> weekStart(today)
    Span.MONTH -> today.withDayOfMonth(1)
    Span.QUARTER -> Quarter.of(today).start
    Span.YEAR -> LocalDate.of(today.year, 1, 1)
}

private fun Span.to(today: LocalDate): LocalDate = when (this) {
    Span.WEEK -> weekStart(today).plusDays(6)
    Span.MONTH -> today.withDayOfMonth(today.lengthOfMonth())
    Span.QUARTER -> Quarter.of(today).end
    Span.YEAR -> LocalDate.of(today.year, 12, 31)
}

/** How active every day was: a light for each, brighter when more got done. */
@Composable
fun ActivityPage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val today = shell.today
    val history = shell.history
    var span by remember { mutableStateOf(Span.YEAR) }
    var chosen by remember(today) { mutableStateOf(today) }
    val from = span.from(today)
    val to = span.to(today)
    val total = remember(history, from, to) { history.total(from, to) }

    Page(gap = 16.dp) {
        BackBar("Activity")
        Headline(if (total.active == 1) "1 active day," else "${total.active} active days,", "out of ${total.days}")
        Choices(Span.entries.map { Triple(it, it.title, null) }, span) { shell.tick(); span = it; chosen = today }
        Card(radius = 30.dp, padding = PaddingValues(horizontal = 16.dp, vertical = 18.dp), gap = 14.dp) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Txt(Say.longDate(chosen), Type.title, lines = 1); Small(about(history, chosen), figures = true) }
                Box(Modifier.size(18.dp).background(lightOf(history, chosen, look), CircleShape))
            }
            Lights(history, span, chosen, look) { if (it != chosen) { chosen = it; shell.tick() } }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp, Alignment.End), Alignment.CenterVertically) {
                Small("Less")
                for (a in listOf(.22f, .45f, .72f, 1f)) Box(Modifier.size(9.dp).background(look.lime.copy(alpha = a), CircleShape))
                Small("More")
            }
        }
        StatSlab(
            Triple(Say.number(total.done.toDouble()), "Finished", null),
            Triple(Say.number(((total.minutes + 30) / 60).toDouble()), "Hours", null),
            Triple(total.keptPart?.let { "$it%" } ?: "–", "Musts kept", null),
        )
        Race(shell)
        GoalChains(shell)
    }
}

private fun about(history: History, date: LocalDate): String {
    val today = history.today
    val first = history.first
    val work = history.work(date)
    return when {
        date > today -> "Ahead of you"
        first == null || date < first -> "Before you started"
        history.ends[date] == DayEnd.REST && (work?.done ?: 0) == 0 -> "Rest day"
        work == null || work.done == 0 -> if (date == today) "Nothing finished yet" else "Nothing finished"
        else -> "${Say.things(work.done)}, ${Say.minutes(work.minutes)}" + when {
            date == today -> " so far"
            history.ends[date] == DayEnd.LEFT_OPEN -> ", ${Say.count(work.open).lowercase()} left open"
            else -> ""
        }
    }
}

private fun lightOf(history: History, date: LocalDate, look: Look): Color {
    val light = history.work(date)?.light ?: 0f
    return when {
        date > history.today || (light == 0f && history.ends[date] != DayEnd.REST) -> look.track
        light == 0f -> look.ink3
        date == history.today -> look.ember
        else -> look.lime.copy(alpha = light)
    }
}

/** One light on the map: which day it is, where, and how big. All in dp. */
private class Dot(val date: LocalDate, val x: Float, val y: Float, val r: Float, val number: Boolean = false, /** One thing out of a day, in the week view. */ val on: Boolean? = null)
private class Word(val text: String, val x: Float, val y: Float, val left: Boolean = false)
private class Map(val dots: List<Dot>, val words: List<Word>, val height: Float)

private fun mapOf(span: Span, w: Float, history: History): Map {
    val today = history.today
    val from = span.from(today)
    val to = span.to(today)
    val days = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }
    val dots = ArrayList<Dot>()
    val words = ArrayList<Word>()
    return when (span) {
        Span.YEAR -> {
            val c = (w - 18) / 31
            val row = c + 2.4f
            for (m in Month.entries) words += Word(m.name.take(1), 0f, (m.value - 1) * row + c / 2, left = true)
            for (d in days) dots += Dot(d, 18 + (d.dayOfMonth - 1) * c + c / 2, (d.monthValue - 1) * row + c / 2, c * .41f)
            Map(dots, words, 12 * row)
        }
        Span.QUARTER -> {
            val monday = weekStart(from)
            val weeks = ((to.toEpochDay() - monday.toEpochDay()) / 7 + 1).toInt()
            val c = w / weeks
            val r = min(c * .43f, 11f)
            for (d in days) {
                val i = (d.toEpochDay() - monday.toEpochDay()).toInt()
                dots += Dot(d, i / 7 * c + c / 2, i % 7 * c + c / 2, r)
                if (d.dayOfMonth == 1) words += Word(Say.month(d.month).take(3), i / 7 * c + 2, 7 * c + 12, left = true)
            }
            Map(dots, words, 7 * c + 22)
        }
        Span.MONTH -> {
            val monday = weekStart(from)
            val c = w / 7
            for (d in DayOfWeek.entries) words += Word(d.name.take(1), (d.value - 1) * c + c / 2, 8f)
            for (d in days) {
                val i = (d.toEpochDay() - monday.toEpochDay()).toInt()
                dots += Dot(d, i % 7 * c + c / 2, 20 + i / 7 * 45f + 22, 16.5f, number = true)
            }
            Map(dots, words, 20 + ((to.toEpochDay() - monday.toEpochDay()) / 7 + 1) * 45f)
        }
        Span.WEEK -> {
            val c = w / 7
            val most = days.maxOf { history.work(it)?.done ?: 0 }.coerceIn(6, 12)
            val step = min(20.5f, 200f / most)
            val h = most * step + 40
            for (d in days) {
                val x = (d.dayOfWeek.value - 1) * c + c / 2
                words += Word(d.dayOfWeek.name.take(1), x, h - 8)
                val done = (history.work(d)?.done ?: 0).coerceAtMost(most)
                for (i in 0 until done.coerceAtLeast(1)) dots += Dot(d, x, h - 32 - i * step, step * .41f, on = done > i)
            }
            Map(dots, words, h)
        }
    }
}

@Composable
private fun Lights(history: History, span: Span, chosen: LocalDate, look: Look, onChoose: (LocalDate) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val w = maxWidth.value
    val map = remember(history, span, w) { mapOf(span, w, history) }
    val choose by rememberUpdatedState(onChoose)
    val measurer = rememberDrawnText()
    val small = type(12, 450)
    val figure = type(14, 540, figures = true)
    Canvas(
        Modifier.fillMaxWidth().height(map.height.dp).semantics { contentDescription = "Your days as lights"; stateDescription = "${Say.longDate(chosen)}, ${about(history, chosen)}" }
            .pointerInput(map) {
                fun pick(at: Offset) {
                    val x = at.x / density
                    val y = at.y / density
                    map.dots.minByOrNull { hypot(it.x - x, it.y - y) }?.takeIf { hypot(it.x - x, it.y - y) < 40 }?.let { choose(it.date) }
                }
                // Sideways picks a day. Up and down still scrolls the page.
                awaitEachGesture {
                    val down = awaitFirstDown()
                    pick(down.position)
                    horizontalDrag(down.id) { pick(it.position); it.consume() }
                }
            },
    ) {
        fun put(text: TextLayoutResult, x: Float, y: Float, left: Boolean, color: Color) =
            drawText(text, color, Offset(x.dp.toPx() - if (left) 0f else text.size.width / 2f, y.dp.toPx() - text.size.height / 2f))
        for (word in map.words) put(measurer.measure(word.text, small), word.x, word.y, word.left, look.ink3)
        for (d in map.dots) {
            val c = Offset(d.x.dp.toPx(), d.y.dp.toPx())
            val r = d.r.dp.toPx()
            val end = history.ends[d.date]
            val light = if (d.on != null) (if (d.on) 1f else 0f) else history.work(d.date)?.light ?: 0f
            val now = d.date == history.today
            when {
                light == 0f && end == DayEnd.REST -> drawCircle(look.ink3, r * .38f, c)
                light == 0f -> drawCircle(look.track.copy(alpha = look.track.alpha * if (d.date > history.today) .7f else 1f), r, c)
                now -> drawCircle(look.ember, r, c)
                else -> drawCircle(look.lime.copy(alpha = light), r, c)
            }
            if (end == DayEnd.LEFT_OPEN && d.on == null) drawCircle(look.ember, r - .8.dp.toPx(), c, style = Stroke(1.6.dp.toPx()))
            if (d.number) put(measurer.measure("${d.date.dayOfMonth}", figure), d.x, d.y, false, if (now || light > .4f) Look.Light.ink else look.ink2)
        }
        map.dots.lastOrNull { it.date == chosen }?.let { drawCircle(look.ink, (it.r + 2.6f).dp.toPx(), Offset(it.x.dp.toPx(), it.y.dp.toPx()), style = Stroke(1.75.dp.toPx())) }
    }
}

/** This week against the last one, both counted up to the same moment. */
@Composable
private fun Race(shell: Shell) {
    val look = LocalLook.current
    val now = shell.now
    val monday = weekStart(shell.today)
    val first = shell.history.first ?: return
    // A week that was not there is nothing to run against.
    if (first > monday.minusDays(1)) return
    val mine by remember(monday, now) { shell.store.doneBetween(monday.atStartOfDay(), now) }.live(null)
    val last by remember(monday, now) { shell.store.doneBetween(monday.minusWeeks(1).atStartOfDay(), now.minusWeeks(1)) }.live(null)
    val a = mine ?: return
    val b = last ?: return
    Card(radius = 30.dp, padding = PaddingValues(horizontal = 18.dp, vertical = 20.dp), gap = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Section(
                when {
                    a == b -> "Level with last week"
                    a > b -> "${Say.count(a - b)} ahead of last week"
                    else -> "${Say.count(b - a)} behind last week"
                },
            )
            Small("Counted up to the same moment on ${Say.weekday(shell.today)}")
        }
        val top = maxOf(a, b, 1)
        for ((name, n, color) in listOf(Triple("This week", a, look.ember), Triple("Last week", b, look.ink3))) Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            Small(name, Modifier.width(72.dp), color = look.ink, lines = 1)
            if (top <= 12) Row(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                for (i in 0 until 12) Box(Modifier.weight(1f).widthIn(max = 16.dp).aspectRatio(1f).background(if (i < n) color else look.track, CircleShape))
            } else Bar(n / top.toFloat(), color, Modifier.weight(1f), height = 12.dp)
            Txt("$n", type(17, 530, figures = true), Modifier.width(30.dp), align = TextAlign.End, lines = 1)
        }
    }
}

/** A chain for every goal: in days for something daily, in weeks for the rest. */
@Composable
private fun GoalChains(shell: Shell) {
    val today = shell.today
    val did by remember { shell.store.did() }.live(emptyMap())
    val rest = shell.settings.hours.restDays
    val runs = remember(shell.aims, did, today) {
        shell.aims.filter { it.target.state == TargetState.ACTIVE }.mapNotNull { aim ->
            GoalRuns.of(aim.steps, aim.steps.flatMap { did[it.id].orEmpty() }, today, rest)?.let { aim to it }
        }
    }
    if (runs.isEmpty()) return
    Card(radius = 30.dp, padding = PaddingValues(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 12.dp)) {
        Section("A chain for each goal", Modifier.padding(bottom = 6.dp))
        runs.forEach { (aim, run) -> GoalLine(aim, run) }
    }
}

@Composable
private fun GoalLine(aim: Aim, run: GoalRun) = Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    val live = aim.steps.filter { !it.stopped && !it.finished }
    Column(Modifier.weight(1f)) {
        Txt(live.singleOrNull()?.title ?: aim.goal.title, Type.title, lines = 1)
        Small(if (run.daily) "Every day" else "${Say.count(run.perWeek)} a week", lines = 1)
    }
    LinkRow(run.last.map { if (it == null) Bead.TODAY else if (it) Bead.DONE else Bead.AHEAD }, 11.dp, part = .4f)
    Txt("${run.count} ${if (run.daily) (if (run.count == 1) "day" else "days") else if (run.count == 1) "week" else "weeks"}", type(16, 530, figures = true), Modifier.width(68.dp), align = TextAlign.End, lines = 1)
}
