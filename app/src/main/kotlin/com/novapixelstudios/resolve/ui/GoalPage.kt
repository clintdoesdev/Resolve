package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.data.Aim
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Dot
import com.novapixelstudios.resolve.design.EmberCardBrush
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Label
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Sheet
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.StateDot
import com.novapixelstudios.resolve.design.Tag
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.Counts
import com.novapixelstudios.resolve.planner.PaceState
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.Step
import com.novapixelstudios.resolve.planner.TargetState
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

/** How a goal reaches today: one line from the year to the quarter to this week to now. */
@Composable
fun GoalPage(id: Long) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val today = shell.today
    val aim = shell.aims.firstOrNull { it.target.id == id } ?: return
    val pace = aim.pace(today)
    val items by remember(today) { shell.store.items(today) }.live(emptyList())
    var menu by remember { mutableStateOf(false) }
    val steps = aim.steps.filter { !it.stopped }
    val now = items.firstOrNull { item -> steps.any { it.id == item.stepId } && !item.state.answered } ?: items.firstOrNull { item -> steps.any { it.id == item.stepId } }
    val active = aim.target.state == TargetState.ACTIVE
    val slipping = active && pace.state == PaceState.SLIPPING

    Page(gap = 16.dp, foot = if (!active) null else ({
        if (slipping) Pill("See the three ways out", Modifier.fillMaxWidth()) { shell.sound.play(Sound.TAP); shell.nav.go(Route.Review(id)) }
        else Pill("Add a step", Modifier.fillMaxWidth()) { shell.sound.play(Sound.TAP); shell.nav.go(Route.StepForm(target = id)) }
    })) {
        BackBar(aim.goal.title) { RoundButton(Icons.Ellipsis, "More") { shell.sound.play(Sound.TAP); menu = true } }
        Headline(aim.target.title, "by ${Say.date(aim.target.end)}")
        Quarters(shell, aim)
        Row {
            if (!active) Tag(aim.target.state.said, if (aim.target.state == TargetState.LANDED) look.limeWash else look.violetWash, if (aim.target.state == TargetState.LANDED) look.limeInk else look.violetInk)
            else if (today < aim.target.start) Tag("Starts ${Say.shortDate(aim.target.start)}", look.card2, look.ink2)
            else when (pace.state) {
                PaceState.SLIPPING -> Tag("Slipping", look.emberWash, look.emberInk)
                PaceState.AHEAD -> Tag("Ahead", look.limeWash, look.limeInk)
                PaceState.LANDED -> Tag("Landed", look.limeWash, look.limeInk)
                PaceState.ON_PACE -> Tag("On pace", look.limeWash, look.limeInk)
            }
        }
        Column(Modifier.padding(top = 4.dp)) {
            Node("${aim.goal.year}", aim.goal.title, aim.goal.why.ifBlank { "One goal for the year" }, first = true)
            Node(aim.target.quarter.name, "${Say.number(aim.done)} of ${Say.number(aim.target.amount)} ${aim.target.unit}", if (pace.weeksLeft > 0) "${weeks(pace.weeksLeft)} left" else "The quarter is over")
            val week = today.get(WeekFields.ISO.weekOfWeekBasedYear())
            Node("Week $week", weekPlan(steps, today), weekSub(steps, today), last = now == null)
            if (now != null) Node("Today", now.title, listOfNotNull(Say.minutes(now.minutes), now.start?.let { "at ${Say.time(it)}" }).joinToString(" "), on = true, last = true)
        }
        if (active) Card(padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
            Label("Steps", Modifier.padding(top = 8.dp, bottom = 4.dp))
            if (steps.isEmpty()) Small("No steps yet. A step is the thing you repeat, like a run or an hour of writing.", Modifier.padding(4.dp), size = 15)
            steps.forEach { step ->
                Row(
                    Modifier.press { shell.sound.play(Sound.TAP); shell.nav.go(Route.StepForm(id, step.id)) }.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp, vertical = 6.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    if (step.counts == Counts.WHEN_FINISHED) Box(Modifier.press(if (step.finished) "Finished" else "Mark as finished") {
                        shell.act { shell.store.finish(step.id, !step.finished); if (step.finished) shell.sound.tick() else shell.sound.play(Sound.DONE) }
                    }) { StateDot(if (step.finished) Dot.DONE else Dot.OPEN) } else Icon(Icons.Repeat, size = 20.dp, color = look.ink2, modifier = Modifier.padding(start = 4.dp, end = 4.dp))
                    Column(Modifier.weight(1f)) {
                        Txt(step.title, Type.title, color = if (step.finished) look.ink2 else look.ink, lines = 2)
                        Small(listOfNotNull(if (step.days.isEmpty()) null else daysSaid(step.days).replaceFirstChar { it.uppercase() }, step.start?.let { "at ${Say.time(it)}" }, Say.minutes(step.minutes)).joinToString(", "), figures = true)
                    }
                    (step.finishedOn ?: step.due)?.let { Small(Say.shortDate(it), figures = true) }
                }
            }
        }
        if (slipping) SoftPill("Add a step", Modifier.fillMaxWidth(), Icons.Plus) { shell.sound.play(Sound.TAP); shell.nav.go(Route.StepForm(target = id)) }
    }
    if (menu) MenuSheet(shell, aim) { menu = false }
}

/** The four quarters of the goal's year. An empty one is where the next number goes. */
@Composable
private fun Quarters(shell: Shell, aim: Aim) {
    val look = LocalLook.current
    val all = shell.quartersOf(aim.goal.id)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        for (i in 1..4) {
            val there = all[i]
            val on = i == aim.target.quarter.number
            val over = Quarter(aim.goal.year, i).end < shell.today
            val says = there?.let { "${Say.number(it.done)}/${Say.number(it.target.amount)}" } ?: if (over) "–" else "Add"
            Column(
                Modifier.weight(1f).press("Q$i, ${if (there == null) (if (over) "no target" else "add a target") else says}", enabled = !on && (there != null || !over)) {
                    shell.sound.play(Sound.TAP)
                    if (there != null) shell.nav.swap(Route.GoalPage(there.target.id)) else shell.nav.go(Route.GoalForm(goal = aim.goal.id, quarter = i))
                }.heightIn(min = 62.dp).surface(RoundedCornerShape(22.dp), if (on) look.solid else look.card, shade = !on).padding(vertical = 10.dp),
                Arrangement.Center, Alignment.CenterHorizontally,
            ) {
                Txt("Q$i", type(16, 560), color = if (on) look.onSolid else if (over && there == null) look.ink3 else look.ink)
                Txt(says, type(13, figures = true), color = if (on) look.onSolid.copy(alpha = .72f) else look.ink2, lines = 1)
            }
        }
    }
}

@Composable
private fun MenuSheet(shell: Shell, aim: Aim, onClose: () -> Unit) = Sheet(onClose, aim.goal.title) {
    val look = LocalLook.current
    var sure by remember { mutableStateOf(false) }
    if (aim.target.state == TargetState.ACTIVE) SoftPill("Count one more", Modifier.fillMaxWidth(), Icons.Plus) {
        onClose()
        shell.act { shell.store.addGain(aim.target.id, 1.0); shell.sound.play(Sound.DONE); shell.say("${Say.number(aim.done + 1)} of ${Say.number(aim.target.amount)} ${aim.target.unit}") }
    }
    SoftPill("See its pace", Modifier.fillMaxWidth(), Icons.Bars) { onClose(); shell.sound.play(Sound.TAP); shell.nav.go(Route.Review(aim.target.id)) }
    SoftPill("Change the goal", Modifier.fillMaxWidth(), Icons.Pencil) { onClose(); shell.sound.play(Sound.TAP); shell.nav.go(Route.GoalForm(aim.target.id)) }
    if (!sure) SoftPill("Delete the goal", Modifier.fillMaxWidth(), Icons.Trash) { shell.sound.tick(); sure = true }
    else {
        Small("This deletes the goal, its targets and its steps. Days that are over keep what you did.", size = 15)
        Pill("Delete “${aim.goal.title}”", Modifier.fillMaxWidth(), color = look.emberWash, ink = look.emberInk) {
            onClose()
            shell.act { shell.nav.back(); shell.store.deleteGoal(aim.goal.id); shell.sound.play(Sound.DROPPED); shell.say("The goal is gone") }
        }
    }
}

/** One stop on the line from the year to today. */
@Composable
private fun Node(name: String, title: String, sub: String, on: Boolean = false, first: Boolean = false, last: Boolean = false) {
    val look = LocalLook.current
    Row(Modifier.height(IntrinsicSize.Min).fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
        Small(name, Modifier.width(62.dp).padding(top = 17.dp), color = if (on) look.emberInk else look.ink2, lines = 1)
        Box(Modifier.width(11.dp).fillMaxHeight()) {
            Box(Modifier.padding(start = 4.75.dp, top = if (first) 24.dp else 0.dp).width(1.5.dp).then(if (last) Modifier.height(24.dp) else Modifier.fillMaxHeight()).background(look.track))
            Box(Modifier.padding(top = 20.dp).size(11.dp).clip(CircleShape).background(if (on) look.ember else look.ink3))
        }
        Column(
            Modifier.weight(1f).padding(bottom = 8.dp).then(if (on) Modifier.clip(RoundedCornerShape(24.dp)).background(EmberCardBrush) else Modifier.surface(RoundedCornerShape(24.dp))).padding(horizontal = 16.dp, vertical = 13.dp),
        ) {
            Txt(title, Type.title, color = if (on) Color.White else look.ink, lines = 2)
            Small(sub, color = if (on) Color.White.copy(alpha = .92f) else look.ink2, figures = true, lines = 3)
        }
    }
}

internal fun weeks(left: Double): String = when {
    left < 1 -> "${(left * 7).toInt().coerceAtLeast(1)} days".let { if (it == "1 days") "One day" else it }
    else -> (left + .5).toInt().let { "${Say.count(it)} week${if (it == 1) "" else "s"}" }
}

private fun weekDays(steps: List<Step>, today: LocalDate): List<Pair<Step, Int>> {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return steps.map { step -> step to (0L..6).count { step.runsOn(monday.plusDays(it)) } }.filter { it.second > 0 }
}

private fun weekPlan(steps: List<Step>, today: LocalDate): String {
    val list = weekDays(steps, today)
    return if (list.isEmpty()) "Nothing planned" else list.joinToString(", ") { (step, n) -> if (n == 1) step.title else "${step.title}, ${Say.count(n).lowercase()} times" }
}

private fun weekSub(steps: List<Step>, today: LocalDate): String {
    val list = weekDays(steps, today)
    val days = list.sumOf { it.second }
    return if (days == 0) "Add a step to fill this week" else "${Say.minutes(list.sumOf { (s, n) -> s.minutes * n })} over ${if (days == 1) "one day" else "${Say.count(days).lowercase()} days"}"
}
