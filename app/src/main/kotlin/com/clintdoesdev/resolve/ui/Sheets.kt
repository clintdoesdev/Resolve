package com.clintdoesdev.resolve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import com.clintdoesdev.resolve.Route
import com.clintdoesdev.resolve.design.Icons
import com.clintdoesdev.resolve.design.LocalLook
import com.clintdoesdev.resolve.design.Pill
import com.clintdoesdev.resolve.design.RoundButton
import com.clintdoesdev.resolve.design.Sheet
import com.clintdoesdev.resolve.design.Small
import com.clintdoesdev.resolve.design.SoftPill
import com.clintdoesdev.resolve.design.TimeWheels
import com.clintdoesdev.resolve.design.Txt
import com.clintdoesdev.resolve.design.Type
import com.clintdoesdev.resolve.design.press
import com.clintdoesdev.resolve.design.type
import com.clintdoesdev.resolve.planner.Item
import com.clintdoesdev.resolve.planner.Say
import com.clintdoesdev.resolve.planner.State
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

@Composable
fun TimeSheet(title: String, time: LocalTime?, onClose: () -> Unit, onNone: (() -> Unit)? = null, onPick: (LocalTime) -> Unit) {
    val shell = LocalShell.current
    val start = time ?: shell.now.toLocalTime().plusMinutes(30).let { LocalTime.of(it.hour, it.minute / 30 * 30) }
    var t by remember { mutableStateOf(start) }
    Sheet(onClose, title) {
        TimeWheels(t.hour, t.minute, Modifier.padding(vertical = 6.dp)) { h, m ->
            val next = LocalTime.of(h, m)
            if (next != t) { t = next; shell.tick() }
        }
        Pill("Use ${Say.time(t)}", Modifier.fillMaxWidth()) { onPick(t) }
        if (onNone != null) SoftPill("No set time", Modifier.fillMaxWidth()) { onNone() }
    }
}

/** One month to pick a day from. Days that can not be picked are quiet. */
@Composable
fun MonthPicker(chosen: LocalDate?, from: LocalDate, modifier: Modifier = Modifier, onPick: (LocalDate) -> Unit) {
    val look = LocalLook.current
    var month by remember { mutableStateOf(YearMonth.from(chosen ?: from)) }
    Column(modifier, Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Txt("${month.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${month.year}", Type.title, Modifier.padding(start = 6.dp))
            Row {
                RoundButton(Icons.ChevronLeft, "Month before", color = Color.Transparent, shade = false) { if (month > YearMonth.from(from)) month = month.minusMonths(1) }
                RoundButton(Icons.ChevronRight, "Next month", color = Color.Transparent, shade = false) { month = month.plusMonths(1) }
            }
        }
        Row(Modifier.fillMaxWidth()) { for (d in listOf("M", "T", "W", "T", "F", "S", "S")) Small(d, Modifier.weight(1f), 13, align = TextAlign.Center) }
        val first = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        for (week in 0..5) {
            val days = List(7) { first.plusDays(week * 7L + it) }
            if (days.first() > month.atEndOfMonth()) break
            Row(Modifier.fillMaxWidth()) {
                for (day in days) Box(Modifier.weight(1f).height(48.dp), Alignment.Center) {
                    if (YearMonth.from(day) != month) return@Box
                    val ok = day >= from
                    val on = day == chosen
                    Box(
                        Modifier.press(Say.longDate(day), enabled = ok) { onPick(day) }.size(44.dp).clip(CircleShape).background(if (on) look.solid else Color.Transparent), Alignment.Center,
                    ) { Txt("${day.dayOfMonth}", type(16, if (on) 560 else 400, figures = true), color = if (on) look.onSolid else if (ok) look.ink else look.ink3.copy(alpha = .5f)) }
                }
            }
        }
    }
}

@Composable
fun DateSheet(title: String, chosen: LocalDate?, from: LocalDate, onClose: () -> Unit, onNone: (() -> Unit)? = null, onPick: (LocalDate) -> Unit) = Sheet(onClose, title) {
    val shell = LocalShell.current
    MonthPicker(chosen, from) { shell.tick(); onPick(it) }
    if (onNone != null) SoftPill("No date yet", Modifier.fillMaxWidth()) { shell.tick(); onNone() }
}

/** Asks before something is started long before its time. */
@Composable
fun EarlySheet(item: Item, onClose: () -> Unit, onStart: () -> Unit) {
    val at = Say.time(item.start!!)
    Sheet(onClose, "${item.title} is at $at") {
        Small("Start it now, and the timer runs from now on. It will not call at $at.", size = 16)
        Pill("Start now", Modifier.fillMaxWidth(), Icons.Play) { onClose(); onStart() }
        SoftPill("Wait for $at", Modifier.fillMaxWidth(), Icons.Clock) { onClose() }
    }
}

/** What can be done with an open item. */
@Composable
fun ItemSheet(item: Item, onClose: () -> Unit) {
    val shell = LocalShell.current
    val signed = remember(item.day) { shell.store.day(item.day) }.live(null).value?.signed ?: true
    Sheet(onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Txt(item.title, type(26, 550, 1.12f, -.015f))
            Small(listOfNotNull(item.start?.let { "At ${Say.time(it)}" }, shell.under(item).ifEmpty { null }).joinToString(". "), size = 15)
        }
        if (item.day == shell.today) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Pill(if (item.state == State.RUNNING) "Go on" else if (item.early(shell.now)) "Start now" else "Start", Modifier.weight(1f), Icons.Play) {
                    onClose()
                    shell.tick()
                    shell.act { if (item.state != State.RUNNING || item.paused) shell.store.start(item.id); shell.nav.go(Route.Focus(item.id)) }
                }
                Pill("Done", Modifier.weight(1f), Icons.Check, color = LocalLook.current.card2, ink = LocalLook.current.ink) { onClose(); shell.finish(item) }
            }
            if (shell.offersTwo(item)) SoftPill("Just do two minutes of it", Modifier.fillMaxWidth(), Icons.Hourglass) { onClose(); shell.tick(); shell.nav.go(Route.Two(item.id)) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            SoftPill("Change", Modifier.weight(1f), Icons.Pencil) { onClose(); shell.nav.go(Route.Add(item = item.id)) }
            if (signed) SoftPill("Move or drop", Modifier.weight(1f), Icons.ArrowRight) { onClose(); shell.nav.go(Route.Answer(item = item.id)) }
            else SoftPill("Remove", Modifier.weight(1f), Icons.Trash) { onClose(); shell.act { shell.store.remove(item.id); shell.tick(); shell.say("${item.title} is off the list") } }
        }
    }
}
