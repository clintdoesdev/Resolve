package com.novapixelstudios.resolve.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.data.Aim
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Choices
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Gauge
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.SlideBar
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.Ask
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.QuarterBook
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.TargetState
import java.time.LocalDate
import kotlin.math.roundToInt

/** A target gets its answer in the last seven days of its quarter, or as soon as they are over. */
fun closes(aim: Aim, today: LocalDate): Boolean = aim.target.state == TargetState.ACTIVE && today >= aim.target.end.minusDays(6)

private enum class Next { ON, CHANGE, LEAVE }

/** What a target would go on with, and what is planned for it already. */
private class Onward(val aim: Aim, aims: List<Aim>, val quarter: Quarter) {
    val there: Aim? = aims.firstOrNull { it.goal.title == aim.goal.title && it.target.quarter == quarter && it.target.state == TargetState.ACTIVE && it.target.id != aim.target.id }
    val landed: Boolean = aim.done >= aim.target.amount
    val unit: String = there?.target?.unit ?: aim.target.unit

    /** The number it has when nothing is changed: its own again, or what is left of it. */
    val same: Double = there?.target?.amount ?: if (landed) aim.target.amount else aim.target.amount - aim.done
    val usual: Double = there?.target?.amount ?: aim.target.amount
}

/** Every target of a quarter gets an answer, the way every day does: it goes on, it changes, or it stops. */
@Composable
fun CloseQuarterPage(quarter: Quarter) {
    val shell = LocalShell.current
    val today = shell.today
    var closing by remember { mutableStateOf(false) }
    // The list stays as it was while the answers are being written down.
    val kept = remember { mutableStateOf(emptyList<Aim>()) }
    if (!closing) kept.value = shell.aims.filter { it.target.quarter <= quarter && closes(it, today) }
    val list = kept.value
    val next = maxOf(quarter.next, Quarter.of(today))
    val rows = remember(list, shell.aims) { list.map { Onward(it, shell.aims, next) } }
    val answers = remember { mutableStateMapOf<Long, Next>() }
    val numbers = remember { mutableStateMapOf<Long, Double>() }
    val book = remember(shell.history, quarter) { QuarterBook.of(quarter, shell.history) }
    val year by remember(next.year) { shell.store.year(next.year) }.live(null)

    fun close() = shell.act {
        closing = true
        val all = rows.associate { row ->
            row.aim.target.id to when (answers[row.aim.target.id] ?: Next.ON) { Next.ON -> row.same; Next.CHANGE -> numbers[row.aim.target.id] ?: row.usual; Next.LEAVE -> null }
        }
        if (!shell.did { shell.store.closeQuarter(all) }) { closing = false; return@act }
        shell.haptics.play(Feeling.LAND)
        shell.say("${quarter.name} is closed")
        // What a new year is for is chosen first. Its numbers come after that.
        shell.nav.swap(if (next.year > quarter.year && year?.signed != true) Route.YearGoals(next.year) else Route.PlanQuarter(next.year, next.number))
    }

    Page(gap = 16.dp, foot = {
        if (list.isEmpty()) Pill("Plan ${next.name}", Modifier.fillMaxWidth()) { shell.nav.swap(Route.PlanQuarter(next.year, next.number)) }
        else Pill("Close ${quarter.name}", Modifier.fillMaxWidth(), enabled = !closing, onClick = ::close)
    }) {
        BackBar("Close ${quarter.name}")
        val landed = rows.count { it.landed }
        val short = rows.size - landed
        when {
            rows.isEmpty() -> Headline("Every goal", "has its answer")
            landed == 0 -> Headline("Nothing landed,", if (short == 1) "one fell short" else "${Say.count(short).lowercase()} fell short")
            short == 0 -> Headline("${Say.count(landed)} landed,", "none fell short")
            else -> Headline("${Say.count(landed)} landed,", "${Say.count(short).lowercase()} fell short")
        }
        if (book.days > 0) Weeks(book)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (row in rows) {
                val id = row.aim.target.id
                val answer = answers[id] ?: Next.ON
                Verdict(row, answer, numbers[id] ?: row.usual, onAnswer = { shell.tick(); answers[id] = it }) { numbers[id] = it; shell.haptics.play(Feeling.TICK) }
            }
        }
        if (rows.isEmpty()) ShareQuarter(shell, quarter)
        else if (next.year > quarter.year) Small("What goes on becomes a goal of ${next.year}. You can still take it out when you sign the year.", Modifier.padding(horizontal = 4.dp), size = 15)
    }
}

/** How a quarter went, in one line. Days that were planned as rest are not held against it. */
fun said(book: QuarterBook): String = if (book.rest > 0) "${Say.days(book.resolved)} resolved, ${book.rest} for rest" else "${book.resolved} of ${Say.days(book.days)} resolved"

/** Thirteen weeks as bars: how many days of each were resolved. */
@Composable
private fun Weeks(book: QuarterBook) {
    val look = LocalLook.current
    val calm = LocalCalm.current
    var up by remember { mutableStateOf(calm) }
    LaunchedEffect(Unit) { up = true }
    val k by animateFloatAsState(if (up) 1f else 0f, tween(900, delayMillis = 150, easing = FastOutSlowInEasing), label = "weeks")
    Column(Modifier.clearAndSetSemantics { contentDescription = "${said(book)}, in thirteen weeks" }.padding(horizontal = 4.dp), Arrangement.spacedBy(10.dp)) {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Small(said(book), size = 15, figures = true)
            Small("13 weeks", size = 15, figures = true)
        }
        Canvas(Modifier.fillMaxWidth().height(34.dp)) {
            val gap = 4.dp.toPx()
            val wide = (size.width - gap * 12) / 13
            val round = CornerRadius(4.dp.toPx())
            book.weeks.forEachIndexed { i, week ->
                val x = i * (wide + gap)
                drawRoundRect(look.track, Offset(x, 0f), Size(wide, size.height), round)
                // A rest day that was planned is not a gap, but it is not lit either.
                val rest = (week.resolved + week.rest) / week.days.toFloat() * k
                if (week.rest > 0) drawRoundRect(look.ink3.copy(alpha = .45f), Offset(x, size.height * (1 - rest)), Size(wide, size.height * rest), round)
                val done = week.resolved / week.days.toFloat() * k
                if (done > 0) drawRoundRect(look.lime, Offset(x, size.height * (1 - done)), Size(wide, size.height * done), round)
            }
        }
    }
}

@Composable
private fun Verdict(row: Onward, answer: Next, number: Double, onAnswer: (Next) -> Unit, onNumber: (Double) -> Unit) {
    val look = LocalLook.current
    val aim = row.aim
    val off = aim.done - aim.target.amount
    val color = if (row.landed) look.lime else look.ember
    val ink = if (row.landed) look.limeInk else look.emberInk
    val many = Say.number(kotlin.math.abs(off)).let { n -> n.toIntOrNull()?.let(Say::count) ?: n }
    val word = if (off > 0) "$many over" else if (off < 0) "$many short" else "Landed"
    val name = row.quarter.name
    Card(radius = 28.dp, padding = PaddingValues(16.dp), gap = 14.dp) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            val part = (aim.done / aim.target.amount).toFloat()
            Gauge(54.dp, part, 6.dp, color) { if (row.landed) Icon(Icons.Check, size = 20.dp, color = ink) else Txt("${(part * 100).roundToInt()}%", type(14, 560, 1.1f, figures = true)) }
            Column(Modifier.weight(1f)) {
                Txt(aim.goal.title, Type.title, lines = 2)
                Small("${Say.number(aim.done)} of ${Say.number(aim.target.amount)} ${aim.target.unit}")
            }
            Txt(word, type(14, 540), color = ink, lines = 1)
        }
        Choices(listOf(Triple(Next.ON, "Carry on", null), Triple(Next.CHANGE, "Change", null), Triple(Next.LEAVE, "Let go", null)), answer, onChoose = onAnswer)
        if (answer == Next.CHANGE) {
            val scale = remember(row.usual) { Ask.scale(row.usual) }
            Column(Modifier.padding(horizontal = 4.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Small("In $name", size = 15)
                    Txt(Say.amount(number, row.unit), type(17, 550))
                }
                SlideBar(scale.indexOf(number).coerceAtLeast(0), 0..scale.lastIndex step 1, "${aim.goal.title} in $name", say = { Say.amount(scale[it], row.unit) }) { onNumber(scale[it]) }
            }
        } else {
            Small(
                when {
                    answer == Next.LEAVE -> if (row.landed) "It is done. Its steps stop." else "It ends here. Its steps stop."
                    row.there != null -> "${Say.amount(row.same, row.unit)} in $name, the way you planned it."
                    row.landed -> "${Say.amount(row.same, row.unit)} again in $name."
                    else -> "${Say.amount(row.same, row.unit)} left for $name."
                },
                Modifier.padding(horizontal = 4.dp), size = 15,
            )
        }
    }
}

/** The row that leads here, from the Today, the Goals and the Week page. */
@Composable
fun CloseRow(aims: List<Aim>) {
    val shell = LocalShell.current
    val quarter = aims.maxOfOrNull { it.target.quarter } ?: return
    AskRow("Close ${quarter.name}", if (aims.size == 1) "One goal needs its answer" else "${Say.count(aims.size)} goals need an answer") { shell.nav.go(Route.CloseQuarter(quarter.year, quarter.number)) }
}
