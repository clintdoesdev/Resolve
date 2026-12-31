package com.clintdoesdev.resolve.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import com.clintdoesdev.resolve.Route
import com.clintdoesdev.resolve.design.Card
import com.clintdoesdev.resolve.design.Chip
import com.clintdoesdev.resolve.design.Field
import com.clintdoesdev.resolve.design.Fit
import com.clintdoesdev.resolve.design.Icons
import com.clintdoesdev.resolve.design.Label
import com.clintdoesdev.resolve.design.LocalLook
import com.clintdoesdev.resolve.design.Look
import com.clintdoesdev.resolve.design.Pill
import com.clintdoesdev.resolve.design.RoundButton
import com.clintdoesdev.resolve.design.Sheet
import com.clintdoesdev.resolve.design.SlideBar
import com.clintdoesdev.resolve.design.Small
import com.clintdoesdev.resolve.design.SoftPill
import com.clintdoesdev.resolve.design.Txt
import com.clintdoesdev.resolve.design.Type
import com.clintdoesdev.resolve.design.press
import com.clintdoesdev.resolve.design.type
import com.clintdoesdev.resolve.planner.Item
import com.clintdoesdev.resolve.planner.Level
import com.clintdoesdev.resolve.planner.MarkKind
import com.clintdoesdev.resolve.planner.QuickAdd
import com.clintdoesdev.resolve.planner.Routine
import com.clintdoesdev.resolve.planner.Rules
import com.clintdoesdev.resolve.planner.SOMEDAY
import com.clintdoesdev.resolve.planner.Say
import com.clintdoesdev.resolve.planner.State
import com.clintdoesdev.resolve.planner.Step
import com.clintdoesdev.resolve.planner.Stop
import com.clintdoesdev.resolve.planner.TargetState
import com.clintdoesdev.resolve.planner.Typed
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first

/** Turns one typed line into an item. Words light up as the app reads them, and every field can still be set by hand. */
@Composable
fun AddPage(id: Long?, day: LocalDate?, said: String? = null) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val today = shell.today
    var old by remember { mutableStateOf<Item?>(null) }
    var text by rememberSaveable { mutableStateOf(said.orEmpty()) }
    val quick = remember(today) { QuickAdd(today, shell.settings.hours.wake) }
    val typed = remember(text, quick) { if (old == null) quick.read(text) else Typed(text.trim()) }

    // What was set by hand wins over what the words say.
    var handDate by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var handTime by rememberSaveable { mutableStateOf<LocalTime?>(null) }
    var noTime by rememberSaveable { mutableStateOf(false) }
    var handMinutes by rememberSaveable { mutableStateOf<Int?>(null) }
    var handLevel by rememberSaveable { mutableStateOf<Level?>(null) }
    var stepId by rememberSaveable { mutableStateOf<Long?>(null) }
    var every by rememberSaveable { mutableStateOf<Set<DayOfWeek>>(emptySet()) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var parts by rememberSaveable(stateSaver = PartsSaver) { mutableStateOf(emptyList()) }
    var filled by rememberSaveable { mutableStateOf(false) }
    var stop by rememberSaveable { mutableStateOf(Stop.SWIPE) }

    LaunchedEffect(id) {
        if (id == null) return@LaunchedEffect
        val item = shell.store.item(id).first() ?: return@LaunchedEffect shell.nav.back()
        old = item
        // Coming back from another page, what was changed here so far is still there.
        if (filled) return@LaunchedEffect
        filled = true
        text = item.title
        handDate = item.day; handTime = item.start; noTime = item.start == null; handMinutes = item.minutes; handLevel = item.level; stepId = item.stepId; parts = item.parts; stop = item.stop
    }

    val repeats = every.ifEmpty { typed.every }
    val date = handDate ?: typed.date ?: day ?: today
    val time = handTime ?: typed.time.takeUnless { noTime }
    val minutes = if (parts.isNotEmpty()) Routine.minutes(parts) else handMinutes ?: typed.minutes ?: 30
    val level = handLevel ?: if (typed.must) Level.RELENTLESS else Level.FIRM
    val passed = old == null && repeats.isEmpty() && date == today && time != null && time <= shell.now.toLocalTime()
    val signed = old?.let { remember(it.day) { shell.store.day(it.day) }.live(null).value?.signed } ?: false
    val aim = shell.aimOf(stepId)
    // Quiet hours and rest days are kept, whatever is asked for. Whoever counts on this item to ring has to know.
    val hours = shell.settings.hours
    val row = remember(date) { shell.store.day(date) }.live(null).value
    val hushed = when {
        time == null || passed || date == SOMEDAY && repeats.isEmpty() -> null
        !hours.awakeAt(time) -> "${Say.time(time)} is in your quiet hours. It will show, but make no sound."
        repeats.isEmpty() && hours.restsOn(date, row) -> "That is a rest day. It will show, but make no sound."
        else -> null
    }

    // Something that runs and gets a later time waits for it again. That stops the timer, so it is said before.
    val running = old?.let { o -> remember(o.id) { shell.store.item(o.id) }.live(o).value?.state == State.RUNNING } ?: false
    val stops = running && (time != old?.start || date != old?.day) && (date > today || time != null && date == today && time > shell.now.toLocalTime())

    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && heard != null) text = heard.replaceFirstChar { it.uppercase() }
    }

    // Only a must rings until it is answered, so whoever asks for that gets a must. Until the day is signed it can be changed
    // there, and an item that lost its place that way does not get it back because of another word.
    val asked = level == Level.RELENTLESS && old.let { it == null || it.must || it.level != Level.RELENTLESS || it.start == null }
    val must = asked && time != null && date != SOMEDAY

    fun save() = shell.act {
        val title = typed.title
        val before = old
        suspend fun full() = shell.store.items(date).first().count { it.must && it.id != before?.id } >= Rules.MUSTS
        when {
            before != null -> {
                val none = must && !before.must && full()
                val after = shell.store.edit(before.copy(title = title, day = date, start = time, minutes = minutes, level = level, stepId = stepId, must = before.must || must && !none, parts = parts, stop = stop))
                shell.tick()
                shell.say(
                    when {
                        none -> "Changed. It is no must, that day has three already"
                        stops && after.state == State.OPEN -> "The timer stopped. It starts again " + if (after.day == today) "at ${Say.time(after.start!!)}" else "on ${Say.shortDay(after.day)}"
                        else -> "Changed"
                    },
                )
            }
            repeats.isNotEmpty() -> {
                shell.store.save(Step(title = title, minutes = minutes, days = repeats, start = time, must = asked && time != null, level = level, parts = parts, stop = stop, from = if (date < today) today else date))
                shell.tick()
                shell.say("Repeats ${daysSaid(repeats)}")
            }
            else -> {
                // A signed day says no to a fourth must. Before that, signing is where the three are chosen.
                val none = must && !shell.store.day(date).first().signed && full()
                shell.store.add(Item(day = date, title = title, start = time, minutes = minutes, level = level, stepId = stepId, must = must && !none, parts = parts, stop = stop))
                shell.tick()
                shell.say(if (date == SOMEDAY) "Kept for later" else "Added to ${Say.near(date, today)}${time?.let { ", ${Say.time(it)}" } ?: ""}" + if (none) ". It is no must, that day has three already" else "")
            }
        }
        shell.nav.back()
    }

    Page(gap = 15.dp, foot = {
        Pill(
            when {
                old != null -> "Save"
                repeats.isNotEmpty() -> "Repeat ${daysSaid(repeats)}"
                date == SOMEDAY -> "Keep for later"
                else -> "Add to ${Say.near(date, today)}"
            },
            Modifier.fillMaxWidth(), enabled = typed.title.isNotBlank() && !passed, onClick = ::save,
        )
    }) {
        BackBar(if (id == null) "New item" else "Change item", close = true) {
            if (id == null) RoundButton(Icons.Mic, "Speak it", iconSize = 20.dp) {
                try {
                    listen.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, "Call landlord tomorrow 10am"))
                } catch (_: ActivityNotFoundException) {
                    shell.say("This phone has no speech input")
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("What")
            Card(padding = PaddingValues(18.dp), gap = 12.dp) {
                Line(text, "Call landlord tomorrow 10am", style = type(23, 450, 1.3f, -.01f), lines = 4, focus = id == null, label = "What needs doing", light = remember(quick, look, old) { if (old == null) lit(quick, look) else null }) { text = it }
                if (id == null) Small("Type it how you say it. RESOLVE fills in the rest.")
            }
        }
        if (repeats.isEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Field(Icons.Calendar, if (date == SOMEDAY) "No date" else if (date == today) "Today" else Say.shortDay(date) + " " + Say.shortDate(date).substringAfter(' '), Modifier.weight(1.15f), label = "Day") {
                if (signed) shell.say("The day is signed. Use Move or drop to change its day") else sheet = "date"
            }
            Field(Icons.Clock, time?.let(Say::time) ?: "Any time", Modifier.weight(1f), label = "Start time") { sheet = "time" }
        } else Field(Icons.Clock, time?.let(Say::time) ?: "Any time", Modifier.fillMaxWidth(), label = "Start time") { sheet = "time" }
        if (passed) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Small("${Say.time(time)} has passed today.", Modifier.weight(1f).padding(start = 4.dp), size = 15, color = look.emberInk)
            Chip("Use tomorrow", false) { shell.tick(); handDate = today.plusDays(1) }
        }
        if (stops) Small("It is running now. When you save, the timer stops and it waits for ${if (date == today) Say.time(time!!) else "that day"}.", Modifier.padding(horizontal = 4.dp), size = 15)
        if (hushed != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Small(hushed, Modifier.weight(1f).padding(start = 4.dp), size = 15, color = look.emberInk)
            Chip("Your hours", false) { shell.tick(); shell.nav.go(Route.DayShape) }
        }
        Column {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Label("How long")
                Txt(Say.minutes(minutes), type(17, 530), Modifier.padding(end = 4.dp))
            }
            if (parts.isEmpty()) SlideBar(minutes.coerceIn(5, 180), 5..180 step 5, "How long", say = Say::minutes) { handMinutes = it; shell.haptics.play(com.clintdoesdev.resolve.design.Feeling.TICK) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("If you ignore it")
            Levels(level) { handLevel = it; shell.tick() }
            if (level == Level.RELENTLESS) Small(
                when {
                    time == null -> "Only a must rings until you act, and a must needs a start time."
                    asked -> "It rings until you act. That makes it a must, one of three a day."
                    else -> "It rings until you act on the days you make it a must."
                },
                Modifier.padding(horizontal = 4.dp),
            )
            if (level == Level.RELENTLESS) StopField(stop) { sheet = "stop" }
        }
        if (id == null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Repeat")
            WeekDays(repeats) { d -> shell.tick(); every = if (d in repeats) repeats - d else repeats + d }
        }
        val aims = shell.aims.filter { it.target.state == TargetState.ACTIVE && it.steps.any { s -> !s.stopped && !s.finished } }
        if (aims.isNotEmpty() && repeats.isEmpty()) Field(Icons.Target, "Goal", Modifier.fillMaxWidth(), value = aim?.goal?.title ?: "None", arrow = true) { sheet = "goal" }
        PartsField(parts) { sheet = "parts" }
        if (sheet == "goal") Sheet({ sheet = null }, "Which goal does it move?") {
            aims.forEach { a ->
                Small(a.goal.title, Modifier.padding(start = 4.dp, top = 4.dp))
                a.steps.filter { !it.stopped && !it.finished }.forEach { s ->
                    Field(null, s.title, Modifier.fillMaxWidth(), value = if (s.id == stepId) "Chosen" else null) { shell.tick(); stepId = s.id; sheet = null; if (text.isBlank()) text = s.title }
                }
            }
            SoftPill("No goal", Modifier.fillMaxWidth()) { shell.tick(); stepId = null; sheet = null }
        }
    }
    when (sheet) {
        "parts" -> PartsSheet(parts, onClose = { sheet = null }) { parts = it; shell.tick(); sheet = null }
        "stop" -> StopSheet(stop, onClose = { sheet = null }) { stop = it }
        "date" -> DateSheet("When?", date.takeIf { it != SOMEDAY }, today, onClose = { sheet = null }, onNone = { handDate = SOMEDAY; handTime = null; noTime = true; sheet = null }) { handDate = it; sheet = null }
        "time" -> TimeSheet("When do you start?", time, onClose = { sheet = null }, onNone = { handTime = null; noTime = true; sheet = null }) { handTime = it; noTime = false; sheet = null }
    }
}

/** Colours the words the app understood: dates and times in ember, lengths in violet. */
private fun lit(quick: QuickAdd, look: Look) = OutputTransformation {
    for (mark in quick.read(asCharSequence().toString()).marks) {
        addStyle(SpanStyle(color = if (mark.kind == MarkKind.LENGTH) look.violetInk else look.emberInk), mark.range.first, mark.range.last + 1)
    }
}

/** What happens if it is ignored: one call, three calls, or an alarm until there is an answer. */
@Composable
fun Levels(level: Level, onPick: (Level) -> Unit) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        for ((l, name, says) in listOf(Triple(Level.QUIET, "Quiet", "one call"), Triple(Level.FIRM, "Firm", "three calls"), Triple(Level.RELENTLESS, "Relentless", "till you act"))) {
            val on = l == level
            val (wash, ink) = when (l) { Level.QUIET -> look.limeWash to look.limeInk; Level.FIRM -> look.violetWash to look.violetInk; Level.RELENTLESS -> look.emberWash to look.emberInk }
            val back by animateColorAsState(if (on) wash else Color.Transparent, label = "level")
            Column(
                Modifier.weight(1f).press(role = Role.RadioButton, state = if (on) "Chosen" else null) { onPick(l) }.heightIn(min = 66.dp).clip(RoundedCornerShape(24.dp)).background(back)
                    .border(1.5.dp, if (on) ink else look.line, RoundedCornerShape(24.dp)).padding(vertical = 8.dp),
                Arrangement.spacedBy(1.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Fit(name, type(16, 560), Modifier.padding(horizontal = 6.dp), if (on) ink else look.ink)
                Fit(says, type(13), Modifier.padding(horizontal = 6.dp), if (on) ink else look.ink2)
            }
        }
    }
}

@Composable
fun WeekDays(chosen: Set<DayOfWeek>, onToggle: (DayOfWeek) -> Unit) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        for (d in DayOfWeek.entries) {
            val on = d in chosen
            val back by animateColorAsState(if (on) look.solid else look.card, label = "day")
            androidx.compose.foundation.layout.Box(
                Modifier.weight(1f).press(d.name.lowercase().replaceFirstChar { it.uppercase() }, Role.Checkbox, state = if (on) "On" else "Off") { onToggle(d) }.heightIn(min = 48.dp).clip(RoundedCornerShape(18.dp)).background(back)
                    .border(1.dp, if (on) Color.Transparent else look.edge, RoundedCornerShape(18.dp)), Alignment.Center,
            ) { Txt(d.name.take(1), Type.label, color = if (on) look.onSolid else look.ink) }
        }
    }
}

fun daysSaid(days: Set<DayOfWeek>): String = when {
    days.size == 7 -> "every day"
    days == DayOfWeek.entries.take(5).toSet() -> "on weekdays"
    days.size == 1 -> "every ${days.first().name.lowercase().replaceFirstChar { it.uppercase() }}"
    else -> "on " + days.sorted().joinToString(" ") { it.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() } }
}

