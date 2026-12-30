package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Bar
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Chip
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Look
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Section
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.BestHours
import com.novapixelstudios.resolve.planner.DayEnd
import com.novapixelstudios.resolve.planner.Honest
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Record
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.State
import com.novapixelstudios.resolve.route
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs

/** Less than this is noise, not a habit. */
private const val OFF = 5

/** What gets in the way: planned time against real time, and why things move. */
@Composable
fun InsightsPage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val today = shell.today
    val quarter = Quarter.of(today)
    val items by remember(quarter) { shell.store.items(quarter.start, today) }.live(null)
    val steps by remember { shell.store.steps() }.live(emptyList())
    val settings by shell.graph.settings.flow.live(shell.settings)
    val list = items ?: return
    val honest = Record.honest(list)
    val why = Record.reasons(list).take(5)
    val worst = honest.firstOrNull { abs(it.off) >= OFF }

    Page(tabs = true, gap = 16.dp) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Small("${quarter.name}, ${Say.days(today.dayOfYear - quarter.start.dayOfYear + 1)}", Modifier.padding(horizontal = 2.dp))
            RoundButton(Icons.Grid, "Your record", iconSize = 20.dp) { shell.nav.go(Route.Record) }
        }
        when {
            worst != null -> Headline(if (worst.off > 0) "You plan ${Say.minutes(worst.planned)}." else "You plan ${Say.minutes(worst.planned)}.", "It takes ${Say.minutes(worst.real)}.")
            honest.isNotEmpty() -> Headline("What you plan", "is what it takes.")
            else -> Headline("Nothing to show yet.", "It takes a few days.")
        }
        if (honest.isEmpty() && why.isEmpty()) Small("Use the timer when you work. After two rounds of the same thing, this page shows how long it really takes, and why other things move.", size = 16)

        if (honest.isNotEmpty()) Card(padding = PaddingValues(horizontal = 18.dp, vertical = 20.dp), gap = 18.dp) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Section("Planned and real", Modifier.weight(1f).padding(end = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(2.dp).height(14.dp).background(look.ink, CircleShape))
                    Small("planned")
                }
            }
            val top = honest.take(4).maxOf { maxOf(it.planned, it.real) } * 1.05f
            honest.take(4).forEach { h -> PlanRow(h, top, h === worst) }
        }
        if (why.isNotEmpty()) Card(padding = PaddingValues(horizontal = 18.dp, vertical = 20.dp), gap = 12.dp) {
            Section("Why things move", Modifier.padding(bottom = 4.dp))
            why.forEachIndexed { i, (reason, n) ->
                Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "${Say.reason(reason)}: $n" }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Txt(Say.reason(reason), type(15), Modifier.width(92.dp), lines = 1)
                    Box(Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(9.dp)).background(look.card2)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(n / why.first().second.toFloat()).clip(RoundedCornerShape(9.dp)).background(if (i == 0) look.ember else look.violet.copy(alpha = .55f)))
                    }
                    Txt("$n", Type.title, Modifier.width(24.dp), align = TextAlign.End)
                }
            }
        }
        // One thing to change, and the button that changes it.
        val step = worst?.stepId?.let { id -> steps.firstOrNull { it.id == id && !it.stopped } }
        val fit = worst?.let(Record::fitting)
        if (step != null && fit != null && fit != step.minutes) Column(
            Modifier.fillMaxWidth().surface(RoundedCornerShape(30.dp), look.slab).padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 18.dp), Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Txt("Give “${step.title}” ${Say.minutes(fit)}", type(20, 560, 1.2f, -.01f), color = look.slabInk)
                Small("Then your plan matches your real days.", size = 15, color = look.slabInk2)
            }
            Pill("Use ${Say.minutes(fit)} from now on", Modifier.fillMaxWidth(), height = 54.dp, color = Color.White, ink = Look.Light.ink) {
                shell.act { shell.store.save(step.copy(minutes = fit)); shell.tick(); shell.say("${step.title} gets ${Say.minutes(fit)} now") }
            }
        }
        val past by remember(today) { shell.store.items(today.minusDays(HOURS_BACK), today) }.live(emptyList())
        val best = remember(past) { windowSaid(BestHours.of(past, shell.graph.now::localAt)) }
        GoRow(Icons.Clock, "Best hours", if (best != null) "You finish most $best" else "When you really finish things") { shell.nav.go(Route.BestHours) }
        val year = remember(shell.history) { shell.history.total(LocalDate.of(today.year, 1, 1), today) }
        if (year.active > 0) GoRow(Icons.Grid, if (year.active == 1) "1 active day" else "${year.active} active days", "Every day of the year as a light") { shell.nav.go(Route.Activity) }
        val monday = weekStart(today)
        if (list.any { it.day >= monday }) Row(
            Modifier.press { shell.nav.go(Route.Week) }.fillMaxWidth().heightIn(min = 72.dp).surface(RoundedCornerShape(24.dp)).padding(horizontal = 18.dp, vertical = 14.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) { Txt("Look back at week ${weekNumber(today)}", Type.title); Small(if (settings.reviewed == monday) "Reviewed" else "Best on a Sunday, in fifteen minutes") }
            Icon(Icons.ChevronRight, size = 20.dp, color = look.ink3)
        }
    }
}

@Composable
private fun PlanRow(h: Honest, top: Float, hot: Boolean) {
    val look = LocalLook.current
    val sign = if (h.off > 0) "+" else if (h.off < 0) "−" else ""
    Column(Modifier.clearAndSetSemantics { contentDescription = "${h.title}: planned ${Say.minutes(h.planned)}, takes ${Say.minutes(h.real)}" }, Arrangement.spacedBy(9.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Txt(h.title, type(16, 530, 1.25f), Modifier.weight(1f), lines = 1)
            Txt("$sign${abs(h.off)} min", type(14, if (hot) 540 else 400), color = if (hot) look.emberInk else look.ink2)
        }
        Bar(h.real / top, if (hot) look.ember else look.ink2, height = 8.dp, mark = h.planned / top)
    }
}

/** Every day so far, as a dot. */
@Composable
fun RecordPage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val today = shell.today
    val ends = yearEnds(shell, today)
    val runs = shell.history.chain
    var chosen by remember { mutableStateOf(today) }
    var quarter by remember { mutableStateOf(Quarter.of(today)) }
    val items by remember(chosen) { shell.store.items(chosen) }.live(emptyList())
    val shown = ends.filterKeys { it >= quarter.start && it <= quarter.end }

    Page(gap = 18.dp) {
        BackBar("Record")
        Headline(
            when (runs.now) { 0 -> "No days in a row."; 1 -> "One day in a row."; else -> "${runs.now} days in a row." },
            if (runs.best > runs.now) "Your best is ${runs.best}." else if (runs.now > 1) "That is your best." else "It starts with one.",
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            for ((end, name) in listOf(DayEnd.RESOLVED to "Resolved", DayEnd.REST to "Rest", DayEnd.LEFT_OPEN to "Left open")) Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (end == DayEnd.REST) Swatch(look.ink3) else DayDot(end, 13)
                    Txt("${shown.values.count { it == end }}", type(23, 560, 1f, figures = true))
                }
                Small(name)
            }
        }
        val end = ends[chosen]
        Row(
            Modifier.press { shell.calendarDay = chosen; shell.nav.start(Route.Calendar) }.fillMaxWidth().heightIn(min = 72.dp).surface(RoundedCornerShape(26.dp)).padding(horizontal = 18.dp, vertical = 14.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Txt(Say.longDate(chosen), Type.title)
                val done = items.count { it.state == State.DONE }
                Small("Day ${chosen.dayOfYear}, " + (if (end == null) "before you started" else end.said) + if (items.isEmpty() || end == null) "" else ", $done of ${items.size} done")
            }
            DayDot(end ?: DayEnd.AHEAD, 22)
        }
        if (Quarter.of(today).number > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 1..Quarter.of(today).number) Chip("Q$i", i == quarter.number) { shell.tick(); quarter = Quarter(today.year, i) }
        }
        Card(radius = 30.dp, padding = PaddingValues(horizontal = 12.dp, vertical = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) { for (d in DayOfWeek.entries) Small(d.name.take(1), Modifier.weight(1f), 13, align = TextAlign.Center) }
            val first = weekStart(quarter.start)
            val last = minOf(quarter.end, LocalDate.of(today.year, today.month, 1).plusMonths(1).minusDays(1).let { if (it < quarter.start) quarter.end else it })
            var week = first
            while (week <= last) {
                Row(Modifier.fillMaxWidth()) {
                    for (i in 0L..6L) {
                        val d = week.plusDays(i)
                        if (d < quarter.start || d > last) { Box(Modifier.weight(1f).height(44.dp)); continue }
                        val e = ends[d] ?: DayEnd.AHEAD
                        Box(
                            Modifier.weight(1f).press("${Say.longDate(d)}, ${if (d < today && ends[d] == null) "before you started" else e.said}", state = if (d == chosen) "Chosen" else null) { shell.tick(); chosen = d }.height(44.dp)
                                .then(if (d == chosen) Modifier.padding(1.dp).background(look.card2, CircleShape) else Modifier),
                            Alignment.Center,
                        ) { DayDot(e, 28) }
                    }
                }
                week = week.plusDays(7)
            }
        }
        if (shown.values.any { it == DayEnd.LEFT_OPEN }) {
            val open = shown.filterValues { it == DayEnd.LEFT_OPEN }.keys.max()
            SoftPill("Answer what ${Say.shortDate(open)} left open", Modifier.fillMaxWidth()) { shell.nav.go(Route.Answer(day = open.route)) }
        }
        if (quarter.end < today) ShareQuarter(shell, quarter)
    }
}
