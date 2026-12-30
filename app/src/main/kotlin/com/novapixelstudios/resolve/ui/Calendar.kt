package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Chip
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Section
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.TabTitle
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.DayEnd
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Record
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.State
import com.novapixelstudios.resolve.route
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

private enum class Show(val text: String) { ALL("All"), MUSTS("Musts"), GOALS("Goals"), REST("Rest days") }

/** A month of the user's own days. The dot under a date says how that day ended. */
@Composable
fun CalendarPage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val today = shell.today
    var chosen by remember { mutableStateOf(shell.calendarDay ?: today).also { shell.calendarDay = null } }
    var month by remember { mutableStateOf(YearMonth.from(chosen)) }
    var show by remember { mutableStateOf(Show.ALL) }
    val from = month.atDay(1)
    val to = month.atEndOfMonth()
    val items by remember(month) { shell.store.items(from, to) }.live(emptyList())
    val days by remember(month) { shell.store.days(from, to) }.live(emptyList())
    val steps by remember { shell.store.steps() }.live(emptyList())
    val settings by shell.graph.settings.flow.live(shell.settings)
    val dayOf = days.associateBy { it.date }
    val itemsOf = items.groupBy { it.day }

    Page(tabs = true, gap = 14.dp) {
        TabTitle("Calendar") {
            if (chosen != today) RoundButton(Icons.Sun, "Back to today") { shell.tick(); chosen = today; month = YearMonth.from(today) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(month.month.name.lowercase().replaceFirstChar { it.uppercase() }, type(18, 530))
                Txt("${month.year}", Type.body, color = look.ink2)
            }
            Row {
                RoundButton(Icons.ChevronLeft, "Month before", color = Color.Transparent, shade = false) { shell.tick(); month = month.minusMonths(1) }
                RoundButton(Icons.ChevronRight, "Next month", color = Color.Transparent, shade = false) { shell.tick(); month = month.plusMonths(1) }
            }
        }
        Column {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) { for (d in listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")) Small(d, Modifier.weight(1f), 13, align = TextAlign.Center, lines = 1) }
            val first = from.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            for (week in 0..5) {
                val row = List(7) { first.plusDays(week * 7L + it) }
                if (row.first() > to) break
                Row(Modifier.fillMaxWidth()) {
                    for (day in row) {
                        if (YearMonth.from(day) != month) { Spacer(Modifier.weight(1f).height(52.dp)); continue }
                        val rest = settings.hours.restsOn(day, dayOf[day])
                        val mark = Record.mark(day, today, dayOf[day], itemsOf[day].orEmpty(), rest)
                        val fits = when (show) {
                            Show.ALL -> true
                            Show.MUSTS -> itemsOf[day].orEmpty().any { it.must }
                            Show.GOALS -> itemsOf[day].orEmpty().any { shell.aimOf(it) != null }
                            Show.REST -> rest
                        }
                        DayCell(day, mark.end, day == chosen, day < today, !fits, itemsOf[day].orEmpty().isNotEmpty() || (day > today && !rest && steps.any { it.runsOn(day) }), Modifier.weight(1f)) {
                            shell.tick()
                            chosen = day
                        }
                    }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            Show.entries.forEach { s -> Chip(s.text, s == show) { shell.tick(); show = s } }
        }
        val big by remember { shell.store.bigDays() }.live(emptyList())
        val nextBig = big.filter { it.date >= today }.minByOrNull { it.date }
        GoRow(Icons.Flag, nextBig?.title ?: "Big days", nextBig?.let { nearSaid(it.daysTo(today)) } ?: "An exam, a launch, a race, and the work before it") { shell.nav.go(Route.BigDays()) }
        val rest = settings.hours.restsOn(chosen, dayOf[chosen])
        val there = itemsOf[chosen].orEmpty()
        val drafted = if (chosen > today && !rest) steps.filter { it.runsOn(chosen) && there.none { item -> item.stepId == it.id } } else emptyList()
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Section("${Say.weekday(chosen)} ${chosen.dayOfMonth}", Modifier.padding(start = 2.dp))
            Small(
                when {
                    rest -> "Rest day"
                    there.isEmpty() && drafted.isEmpty() -> "Open"
                    else -> (there.size + drafted.size).let { if (it == 1) "1 thing" else "$it things" }
                },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (there.map { it as Any } + drafted).forEach { thing ->
                when (thing) {
                    is Item -> Event(thing.title, shell.aimOf(thing)?.goal?.title ?: if (thing.must) "Must" else null, thing.start?.let(Say::time), Say.minutes(thing.minutes), barOf(thing)) {
                        when {
                            thing.state == State.DONE -> shell.nav.go(Route.ProofOf(thing.id))
                            thing.state.answered -> shell.say(if (thing.state == State.MOVED) "It was moved" else "It was dropped")
                            thing.day < today -> shell.nav.go(Route.Answer(day = thing.day.route))
                            else -> shell.nav.go(Route.Add(item = thing.id))
                        }
                    }
                    is com.novapixelstudios.resolve.planner.Step -> Event(thing.title, shell.aimOf(thing.id)?.goal?.title ?: "Repeats", thing.start?.let(Say::time), Say.minutes(thing.minutes), look.track) {
                        shell.nav.go(Route.StepForm(thing.targetId, thing.id))
                    }
                }
            }
            if (chosen >= today) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                com.novapixelstudios.resolve.design.SoftPill("Add", Modifier.weight(1f), Icons.Plus) { shell.nav.go(Route.Add(day = chosen.route)) }
                if (chosen > today && chosen.dayOfWeek !in settings.hours.restDays) com.novapixelstudios.resolve.design.SoftPill(if (rest) "Not a rest day" else "Rest day", Modifier.weight(1f), Icons.Leaf) {
                    shell.tick()
                    shell.act { shell.store.setRest(chosen, !rest); shell.say(if (rest) "${Say.weekday(chosen)} is a normal day again" else "${Say.weekday(chosen)} is for rest. It never counts against you") }
                }
            }
        }
    }
}

@Composable
private fun barOf(item: Item): Color {
    val look = LocalLook.current
    return when (item.state) {
        State.DONE -> look.lime
        State.MOVED, State.DROPPED -> look.violet
        State.RUNNING -> look.ember
        State.OPEN -> if (item.must) look.ember else look.ink3
    }
}

@Composable
private fun DayCell(day: LocalDate, end: DayEnd, on: Boolean, past: Boolean, dim: Boolean, planned: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    val today = end == DayEnd.TODAY
    val dot = when (end) {
        DayEnd.RESOLVED -> look.lime
        DayEnd.LEFT_OPEN, DayEnd.TODAY -> look.ember
        DayEnd.REST -> look.ink3
        DayEnd.NOT_SIGNED -> Color.Transparent
        DayEnd.AHEAD -> if (planned) look.ink3 else Color.Transparent
    }
    val said = when (end) {
        DayEnd.RESOLVED -> ", resolved"; DayEnd.LEFT_OPEN -> ", left open"; DayEnd.REST -> ", rest"; DayEnd.TODAY -> ", today"; DayEnd.NOT_SIGNED -> ""; DayEnd.AHEAD -> if (planned) ", planned" else ""
    }
    Column(modifier.press(Say.longDate(day) + said, onClick = onClick).height(52.dp), Arrangement.spacedBy(1.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(if (on) look.solid else Color.Transparent), Alignment.Center) {
            Txt("${day.dayOfMonth}", type(16, if (on || today) 560 else 400, 1.2f, figures = true), color = (if (on) look.onSolid else if (past) look.ink2 else look.ink).let { if (dim) it.copy(alpha = .35f) else it })
        }
        Box(Modifier.size(5.dp).clip(CircleShape).background(if (dim) dot.copy(alpha = dot.alpha * .35f) else dot))
    }
}

@Composable
private fun Event(title: String, sub: String?, time: String?, length: String, bar: Color, onClick: () -> Unit) {
    val look = LocalLook.current
    Row(
        Modifier.press(onClick = onClick).fillMaxWidth().heightIn(min = 66.dp).surface(RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 13.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(34.dp).clip(CircleShape).background(bar))
        Column(Modifier.weight(1f)) {
            Txt(title, Type.title, lines = 2)
            if (sub != null) Small(sub, lines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Txt(time ?: "–", type(17, 530, 1.25f, figures = true), color = if (time == null) look.ink2 else look.ink)
            Small(length)
        }
    }
}
