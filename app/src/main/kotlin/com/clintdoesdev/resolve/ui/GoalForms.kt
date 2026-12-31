package com.clintdoesdev.resolve.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.clintdoesdev.resolve.Route
import com.clintdoesdev.resolve.design.Card
import com.clintdoesdev.resolve.design.Chip
import com.clintdoesdev.resolve.design.Feeling
import com.clintdoesdev.resolve.design.Field
import com.clintdoesdev.resolve.design.Headline
import com.clintdoesdev.resolve.design.Icons
import com.clintdoesdev.resolve.design.Label
import com.clintdoesdev.resolve.design.LocalLook
import com.clintdoesdev.resolve.design.Pill
import com.clintdoesdev.resolve.design.SlideBar
import com.clintdoesdev.resolve.design.Small
import com.clintdoesdev.resolve.design.SoftPill
import com.clintdoesdev.resolve.design.Switch
import com.clintdoesdev.resolve.design.Txt
import com.clintdoesdev.resolve.design.Type
import com.clintdoesdev.resolve.design.press
import com.clintdoesdev.resolve.design.type
import com.clintdoesdev.resolve.planner.Counts
import com.clintdoesdev.resolve.planner.Goal
import com.clintdoesdev.resolve.planner.Level
import com.clintdoesdev.resolve.planner.ProofKind
import com.clintdoesdev.resolve.planner.Quarter
import com.clintdoesdev.resolve.planner.Routine
import com.clintdoesdev.resolve.planner.Say
import com.clintdoesdev.resolve.planner.Step
import com.clintdoesdev.resolve.planner.Stop
import com.clintdoesdev.resolve.planner.Target
import com.clintdoesdev.resolve.planner.TargetState
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

/** The words for what makes a number go up. */
private fun counted(c: Counts, unit: String): Pair<String, String> = when (c) {
    Counts.EACH_TIME -> "Each time" to "Every time you finish the step counts as one"
    Counts.LOGGED_NUMBER -> "A number" to "You write down how many ${unit.ifBlank { "you did" }} each time"
    Counts.WHEN_FINISHED -> "When done" to "The step takes a few days, and counts as one when it is finished for good"
}

/** How many of the days from [from] to [to] are in [days]. */
private fun sessions(days: Set<DayOfWeek>, from: LocalDate, to: LocalDate): Int =
    if (to < from) 0 else (0..ChronoUnit.DAYS.between(from, to)).count { from.plusDays(it).dayOfWeek in days }

/** One goal: what it is, its number for one quarter, and the first step that repeats. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalFormPage(targetId: Long?, goalId: Long?, quarterNo: Int?, forYear: Int? = null) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val today = shell.today
    val old = shell.aims.firstOrNull { it.target.id == targetId }
    // One more quarter for a goal that is there: its last target says what to start from.
    val before = shell.aims.filter { it.goal.id == goalId }.maxByOrNull { it.target.quarter }
    val known = old ?: before
    val year = known?.goal?.year ?: forYear ?: today.year

    var title by rememberSaveable { mutableStateOf(known?.goal?.title.orEmpty()) }
    var why by rememberSaveable { mutableStateOf(known?.goal?.why.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(known?.target?.amount?.let { Say.number(it).replace(",", "") }.orEmpty()) }
    var unit by rememberSaveable { mutableStateOf(known?.target?.unit.orEmpty()) }
    var quarter by rememberSaveable { mutableIntStateOf(quarterNo ?: old?.target?.quarter?.number ?: if (year > today.year) 1 else Quarter.of(today).number) }

    var step by rememberSaveable { mutableStateOf("") }
    var minutes by rememberSaveable { mutableIntStateOf(45) }
    var days by remember { mutableStateOf(emptySet<DayOfWeek>()) }
    var time by remember { mutableStateOf<LocalTime?>(null) }
    var counts by rememberSaveable { mutableStateOf(Counts.EACH_TIME) }
    var keep by rememberSaveable { mutableStateOf(true) }
    var clock by remember { mutableStateOf(false) }

    val q = Quarter(year, quarter)
    val from = maxOf(q.start, today)
    val n = amount.trim().toDoubleOrNull()?.takeIf { it > 0 }
    val weeks = ChronoUnit.DAYS.between(from, q.end).plus(1).coerceAtLeast(1) / 7.0
    val hasSteps = before != null && before.steps.any { !it.stopped && !it.finished }
    val asksStep = old == null && !(hasSteps && keep)
    val ready = title.isNotBlank() && n != null && unit.isNotBlank() && (!asksStep || step.isBlank() || days.isNotEmpty() || counts == Counts.WHEN_FINISHED)

    fun save() = shell.act {
        val name = Say.amount(n!!, unit.trim())
        if (old != null) {
            val t = old.target
            val same = t.quarter == q
            shell.store.save(old.goal.copy(title = title.trim(), why = why.trim()))
            shell.store.save(
                t.copy(
                    title = name, amount = n, unit = unit.trim(), quarter = q,
                    start = if (same) t.start else from, end = if (same) t.end else q.end,
                ),
            )
            shell.tick()
            shell.nav.back()
        } else {
            val goal = before?.goal?.copy(title = title.trim(), why = why.trim()) ?: Goal(title = title.trim(), why = why.trim(), year = year)
            val target = Target(goalId = 0, title = name, amount = n, unit = unit.trim(), quarter = q, start = from)
            val first = if (asksStep && step.isNotBlank()) {
                Step(
                    title = step.trim(), minutes = minutes, days = days, start = time, from = from, counts = counts,
                    proof = if (counts == Counts.LOGGED_NUMBER) ProofKind.NUMBER else ProofKind.NONE, proofUnit = if (counts == Counts.LOGGED_NUMBER) unit.trim() else null,
                )
            } else {
                null
            }
            val id = shell.store.plant(goal, target, first, stepsOf = before?.target?.id?.takeIf { hasSteps && keep })
            shell.tick()
            // From choosing what a year is for, it goes back there.
            if (forYear != null) shell.nav.back() else shell.nav.swap(Route.GoalPage(id))
        }
    }

    Page(gap = 16.dp, foot = {
        Pill(if (old != null) "Save" else if (before != null) "Add ${q.name}" else "Set the goal", Modifier.fillMaxWidth(), enabled = ready, onClick = ::save)
    }) {
        BackBar(if (old != null) "Change the goal" else if (before != null) q.name else "New goal", close = true)
        if (known == null) Headline("What is", "$year for?")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Goal")
            BoxedLine(title, "Run a half marathon", focus = known == null, label = "Goal for the year") { title = it }
            BoxedLine(why, "Why it matters, in one line", label = "Why it matters") { why = it }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Its number for one quarter")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BoxedLine(amount, "36", Modifier.weight(.7f), KeyboardType.Decimal, label = "How many", filter = { text -> text.filter { it.isDigit() || it == '.' }.take(9) }) { amount = it }
                BoxedLine(unit, "runs", Modifier.weight(1.3f), label = "Of what", filter = { it.take(24) }) { unit = it }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 1..4) if (Quarter(year, i).end >= today || i == quarter) Chip("Q$i", i == quarter) { shell.tick(); quarter = i }
            }
            if (n != null && unit.isNotBlank()) Small("${Say.amount(n, unit.trim())} by ${Say.date(q.end)}. That is ${rate(n / weeks)}.", Modifier.padding(horizontal = 4.dp), size = 15)
        }
        if (hasSteps && old == null) Toggle("Keep the same steps", before.steps.filter { !it.stopped && !it.finished }.joinToString(", ") { it.title }, keep) { shell.tick(); keep = !keep }
        if (asksStep) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("The first step")
                BoxedLine(step, "Run 5 km", label = "The step") { step = it }
                CountsPicker(counts, unit) { shell.tick(); counts = it }
            }
            if (step.isNotBlank()) {
                Length(minutes) { minutes = it; shell.haptics.play(Feeling.TICK) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("On these days")
                    WeekDays(days) { d -> shell.tick(); days = if (d in days) days - d else days + d }
                    Field(Icons.Clock, time?.let(Say::time) ?: "Any time", Modifier.fillMaxWidth(), label = "Start time") { clock = true }
                    if (n != null && counts == Counts.EACH_TIME && days.isNotEmpty()) {
                        val can = sessions(days, from, q.end)
                        val need = ceil(n / weeks - 1e-9).toInt()
                        Small(
                            if (can >= n) "${Say.count(days.size)} a week makes $can by ${Say.date(q.end)}. That is enough."
                            else if (need > 7) "$can by ${Say.date(q.end)} is less than ${Say.number(n)}. A smaller number fits a week better."
                            else "${Say.count(days.size)} a week makes $can by ${Say.date(q.end)}. It takes ${Say.count(need).lowercase()}.",
                            Modifier.padding(horizontal = 4.dp), size = 15, color = if (can >= n) look.ink2 else look.emberInk,
                        )
                    }
                }
            } else {
                Small("The step is what you repeat to get there. You can add it later too.", Modifier.padding(horizontal = 4.dp), size = 15)
            }
        }
    }
    if (clock) TimeSheet("When do you start?", time, onClose = { clock = false }, onNone = { time = null; clock = false }) { time = it; clock = false }
}

/** "3 a week", "one every 3 weeks". */
private fun rate(perWeek: Double): String = Say.perWeek(if (perWeek > 1) ceil(perWeek - 1e-9) else perWeek)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CountsPicker(chosen: Counts, unit: String, onPick: (Counts) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        Counts.entries.forEach { c -> Chip(counted(c, unit).first, c == chosen) { onPick(c) } }
    }
    Small(counted(chosen, unit.trim()).second + ".", Modifier.padding(horizontal = 4.dp), size = 15)
}

/** How long something takes. All the way to the left there is no length, and the timer counts up. */
@Composable
fun Length(minutes: Int, onChange: (Int) -> Unit) = Column {
    val said = { m: Int -> Say.length(m) ?: "Not set" }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Label("How long")
        Txt(said(minutes), type(17, 530), Modifier.padding(end = 4.dp), if (minutes == 0) LocalLook.current.ink2 else LocalLook.current.ink)
    }
    SlideBar(minutes.coerceIn(0, 180), 0..180 step 5, "How long", say = said, onChange = onChange)
}

/** A line with a switch, in a card of its own. */
@Composable
fun Toggle(title: String, sub: String?, on: Boolean, onClick: () -> Unit) = Card(padding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
    Row(
        Modifier.press(role = Role.Switch, state = if (on) "On" else "Off", onClick = onClick).fillMaxWidth().heightIn(min = 52.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Txt(title, Type.title)
            if (sub != null) Small(sub)
        }
        Switch(on)
    }
}

/** The step itself: how long, which days, how loud, and what shows it was done. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StepFormPage(targetId: Long?, stepId: Long?) {
    val shell = LocalShell.current
    val today = shell.today
    val steps by remember { shell.store.steps() }.live(null)
    val list = steps ?: return
    val old = list.firstOrNull { it.id == stepId }
    val aim = shell.aims.firstOrNull { it.target.id == (old?.targetId ?: targetId) }
    val unit = aim?.target?.unit.orEmpty()

    var title by rememberSaveable { mutableStateOf(old?.title.orEmpty()) }
    var minutes by rememberSaveable { mutableIntStateOf(old?.minutes ?: 45) }
    var days by rememberSaveable { mutableStateOf(old?.days ?: emptySet()) }
    var time by rememberSaveable { mutableStateOf(old?.start) }
    var level by rememberSaveable { mutableStateOf(old?.level ?: Level.FIRM) }
    var must by rememberSaveable { mutableStateOf(old?.must ?: false) }
    var counts by rememberSaveable { mutableStateOf(old?.counts ?: aim?.steps?.lastOrNull()?.counts ?: Counts.EACH_TIME) }
    var proof by rememberSaveable { mutableStateOf(old?.proof ?: ProofKind.NONE) }
    var due by rememberSaveable { mutableStateOf(old?.due) }
    var parts by rememberSaveable(stateSaver = PartsSaver) { mutableStateOf(old?.parts.orEmpty()) }
    var stop by rememberSaveable { mutableStateOf(old?.stop ?: Stop.SWIPE) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }

    // A step that ends needs a date or days, a step that repeats needs days.
    val ready = title.isNotBlank() && (days.isNotEmpty() || due != null)

    fun save() = shell.act {
        val kind = if (aim != null && counts == Counts.LOGGED_NUMBER) ProofKind.NUMBER else proof
        shell.store.save(
            (old ?: Step(title = "", from = maxOf(today, aim?.target?.start ?: today), targetId = aim?.target?.id)).copy(
                title = title.trim(), minutes = if (parts.isEmpty()) minutes else Routine.minutes(parts), parts = parts, stop = stop, days = days, start = time, level = level, must = must && time != null,
                counts = counts, proof = kind, proofUnit = if (kind == ProofKind.NUMBER) unit.ifBlank { null } else null, due = due,
            ),
        )
        shell.tick()
        shell.nav.back()
        shell.say(if (old != null) "Changed" else if (days.isEmpty()) "Due ${Say.shortDate(due!!)}" else "${title.trim()}, ${daysSaid(days)}")
    }

    Page(gap = 16.dp, foot = { Pill(if (old == null) "Add the step" else "Save", Modifier.fillMaxWidth(), enabled = ready, onClick = ::save) }) {
        BackBar(aim?.goal?.title ?: "Repeats", close = true)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Step")
            BoxedLine(title, if (counts == Counts.WHEN_FINISHED) "Case study 3" else "Run 5 km", focus = old == null, label = "The step") { title = it }
        }
        if (aim != null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("What counts")
            CountsPicker(counts, unit) { shell.tick(); counts = it }
        }
        if (parts.isEmpty()) Length(minutes) { minutes = it; shell.haptics.play(Feeling.TICK) }
        PartsField(parts) { sheet = "parts" }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("On these days")
            WeekDays(days) { d -> shell.tick(); days = if (d in days) days - d else days + d }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Field(Icons.Clock, time?.let(Say::time) ?: "Any time", Modifier.weight(1f), label = "Start time") { sheet = "time" }
                if (counts == Counts.WHEN_FINISHED || due != null) Field(Icons.Calendar, due?.let { "By ${Say.shortDate(it)}" } ?: "No date", Modifier.weight(1f), label = "Finish by") { sheet = "due" }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("If you ignore it")
            Levels(level) { level = it; shell.tick() }
            if (level == Level.RELENTLESS) StopField(stop) { sheet = "stop" }
        }
        Toggle("A must by default", if (time == null) "Needs a start time first" else "It takes one of the three places on its days", must && time != null) {
            if (time == null) sheet = "must" else { shell.tick(); must = !must }
        }
        if (aim == null || counts != Counts.LOGGED_NUMBER) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("What shows it was done")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((kind, name) in listOf(ProofKind.NONE to "Nothing", ProofKind.NUMBER to "A number", ProofKind.NOTE to "A note", ProofKind.PHOTO to "A photo")) Chip(name, kind == proof) { shell.tick(); proof = kind }
            }
        }
        if (old != null) SoftPill(if (old.stopped) "Start it again" else "Stop repeating it", Modifier.fillMaxWidth(), if (old.stopped) Icons.Repeat else Icons.Trash) {
            shell.act {
                if (old.stopped) shell.store.save(old.copy(stopped = false)) else shell.store.deleteStep(old.id)
                shell.tick()
                shell.nav.back()
                shell.say(if (old.stopped) "${old.title} is back" else "${old.title} stops coming back")
            }
        }
    }
    when (sheet) {
        "time", "must" -> TimeSheet("When do you start?", time, onClose = { sheet = null }, onNone = if (sheet == "time") ({ time = null; must = false; sheet = null }) else null) { if (sheet == "must") must = true; time = it; sheet = null }
        "parts" -> PartsSheet(parts, onClose = { sheet = null }) { parts = it; shell.tick(); sheet = null }
        "stop" -> StopSheet(stop, onClose = { sheet = null }) { stop = it }
        "due" -> DateSheet("Finish it by", due, today, onClose = { sheet = null }, onNone = { due = null; sheet = null }) { due = it; sheet = null }
    }
    LaunchedEffect(old?.id) { if (stepId != null && old == null) shell.nav.back() }
}

/** The targets one goal has in the four quarters of its year. */
fun Shell.quartersOf(goalId: Long) = aims.filter { it.goal.id == goalId }.sortedBy { it.target.quarter }.associateBy { it.target.quarter.number }

internal val TargetState.said: String
    get() = when (this) {
        TargetState.ACTIVE -> "Open"
        TargetState.LANDED -> "Landed"
        TargetState.ROLLED_OVER -> "Rolled over"
        TargetState.RELEASED -> "Released"
    }
