package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Bar
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Label
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Sheet
import com.novapixelstudios.resolve.design.SlideBar
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.guide.FirstTime
import com.novapixelstudios.resolve.guide.Guide
import com.novapixelstudios.resolve.guide.spot
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.Why
import com.novapixelstudios.resolve.route
import java.time.LocalDate

/** Choose what fits: a bar that fills as hours are added, and three places for musts. */
@Composable
fun PickPage(date: LocalDate) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val draft = shell.draft(date)
    var timeFor by remember { mutableStateOf<DraftLine?>(null) }
    var hours by remember { mutableStateOf(false) }
    val over = draft.over > 0

    Page(gap = 16.dp, foot = {
        Pill("Use this day", Modifier.fillMaxWidth(), enabled = draft.picked.isNotEmpty()) {
            shell.sound.play(Sound.TAP)
            if (shell.nav.stack.any { it is Route.Sign }) shell.nav.back() else shell.nav.swap(Route.Sign(date.route))
        }
    }) {
        BackBar("Pick the day") { RoundButton(Icons.Plus, "Add something") { shell.sound.play(Sound.TAP); shell.nav.go(Route.Add(day = date.route)) } }
        if (!draft.ready) return@Page
        Headline(
            if (draft.picked.isEmpty()) "Nothing yet," else "${Say.things(draft.picked.size)},",
            if (over) "${Say.minutes(draft.over)} too much" else "${Say.minutes(draft.minutes)} of ${Say.minutes(draft.free)}",
        )
        Column(Modifier.press("${Say.minutes(draft.free)} free. Change it") { shell.sound.play(Sound.TAP); hours = true }, Arrangement.spacedBy(8.dp)) {
            Bar(draft.minutes.toFloat() / draft.free.coerceAtLeast(1), if (over) look.ember else look.lime, height = 10.dp)
            Small("Change how much time today has")
        }
        val goals = draft.lines.filter { shell.aimOf(it.item) != null }
        val rest = draft.lines - goals.toSet()
        for ((name, lines) in listOf("From your goals" to goals, "Everything else" to rest)) {
            if (lines.isEmpty()) continue
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(name, Modifier.padding(top = 4.dp, bottom = 2.dp))
                lines.forEachIndexed { i, line ->
                    PickRow(shell, line, first = i == 0 && lines === (goals.ifEmpty { rest }), onPick = {
                        draft.toggle(line)
                        if (draft.over > 0 && line.picked) shell.sound.play(Sound.MOVED) else shell.sound.tick()
                    }) {
                        when (draft.toggleMust(line)) {
                            DraftModel.Missing.PLACE -> { shell.sound.tick(); shell.say("Three musts is the limit. Take one off first") }
                            DraftModel.Missing.TIME -> { shell.sound.play(Sound.TAP); timeFor = line }
                            null -> shell.sound.tick()
                        }
                    }
                }
            }
        }
        if (draft.lines.isEmpty()) Small("Nothing is planned for this day. Add something, or give a goal a step that repeats.", size = 16)
    }
    timeFor?.let { line -> TimeSheet("A must needs a start time", line.item.start, onClose = { timeFor = null }) { draft.setTime(line, it, must = true); timeFor = null } }
    if (hours) FreeSheet(draft.free, onClose = { hours = false }) { minutes -> shell.act { shell.store.setFree(date, minutes) }; hours = false }
    FirstTime("pick", Guide.Picking, ready = draft.lines.isNotEmpty())
}

@Composable
private fun PickRow(shell: Shell, line: DraftLine, first: Boolean, onPick: () -> Unit, onMust: () -> Unit) {
    val look = LocalLook.current
    val item = line.item
    val sub = listOfNotNull(
        shell.aimOf(item)?.goal?.title,
        item.start?.let { "at ${Say.time(it)}" },
        when {
            line.why == Why.NO_DATE -> "No date"
            line.why == Why.BEHIND -> "Behind plan"
            item.moves > 0 -> if (item.moves == 1) "Moved once" else "Moved ${item.moves} times"
            line.why == Why.DUE && shell.aimOf(item) == null -> "Repeats"
            else -> null
        },
    ).joinToString(", ").replaceFirstChar { it.uppercase() }
    Row(
        Modifier.press(role = Role.Checkbox, state = if (line.picked) "Picked" else "Not picked", onClick = onPick).fillMaxWidth().heightIn(min = 72.dp)
            .surface(RoundedCornerShape(24.dp)).padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).then(if (line.picked) Modifier.clip(CircleShape).background(look.solid) else Modifier.border(1.75.dp, look.ink3, CircleShape)), Alignment.Center,
        ) { if (line.picked) Icon(Icons.Check, size = 16.dp, color = look.onSolid) }
        Column(Modifier.weight(1f)) {
            Txt(item.title, Type.title, color = if (line.picked) look.ink else look.ink2, lines = 2)
            Small(if (sub.isEmpty()) Say.minutes(item.minutes) else "$sub, ${Say.minutes(item.minutes)}", figures = true, lines = 2)
        }
        val on = item.must
        Box(
            (if (first) Modifier.spot("must") else Modifier).press(if (on) "A must" else "Make it a must", state = if (on) "On" else "Off", onClick = onMust).heightIn(min = 48.dp),
            Alignment.Center,
        ) {
            Box(Modifier.heightIn(min = 34.dp).clip(CircleShape).background(if (on) look.emberWash else Color.Transparent).border(1.dp, if (on) Color.Transparent else look.line, CircleShape).padding(horizontal = 13.dp), Alignment.Center) {
                Txt("Must", type(14, 560), color = if (on) look.emberInk else look.ink2)
            }
        }
    }
}

/** How much time a day has for the plan. */
@Composable
fun FreeSheet(minutes: Int, onClose: () -> Unit, onPick: (Int) -> Unit) {
    var m by remember { mutableStateOf(minutes) }
    Sheet(onClose, "How much time is free?") {
        Txt(Say.minutes(m), type(46, 300, 1.05f, -.035f, figures = true))
        SlideBar(m, 60..840 step 15, "Free time", say = Say::minutes) { m = it }
        Small("Leave out sleep, meals, travel and fixed work. Six hours is a full day for most people.")
        Pill("Use ${Say.minutes(m)}", Modifier.fillMaxWidth().padding(top = 4.dp)) { onPick(m) }
    }
}
