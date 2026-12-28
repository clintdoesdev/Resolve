package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.data.Aim
import com.novapixelstudios.resolve.design.Bar
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Look
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.TabTitle
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.DayEnd
import com.novapixelstudios.resolve.planner.PaceState
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Record
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.TargetState
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The year as 365 marks in a circle, with the goals under it. */
@Composable
fun GoalsPage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val today = shell.today
    val quarter = Quarter.of(today)
    val ends = yearEnds(shell, today)
    val active = shell.aims.filter { it.target.state == TargetState.ACTIVE }
    val now = active.filter { it.target.quarter <= quarter }
    val later = active.filter { it.target.quarter > quarter }
    val over = shell.aims.filter { it.target.state != TargetState.ACTIVE && it.goal.year == today.year }

    Page(tabs = true, gap = 16.dp) {
        TabTitle("${today.year}") { RoundButton(Icons.Plus, "Add a goal", iconSize = 22.dp) { shell.sound.play(Sound.TAP); shell.nav.go(Route.GoalForm()) } }
        Box(Modifier.align(Alignment.CenterHorizontally).size(300.dp), Alignment.Center) {
            YearDial(today, ends, look, Modifier.fillMaxSize())
            Column(Modifier.clearAndSetSemantics { contentDescription = "Day ${today.dayOfYear} of ${today.lengthOfYear()}" }, horizontalAlignment = Alignment.CenterHorizontally) {
                Txt("${today.dayOfYear}", type(66, 300, 1f, -.045f, figures = true))
                Small("of ${today.lengthOfYear()} days", Modifier.padding(top = 4.dp), size = 15)
            }
        }
        if (quarter.closingOn(today) && now.isNotEmpty() || now.any { it.target.end < today }) Row(
            Modifier.press { shell.sound.play(Sound.TAP); shell.nav.go(Route.Week) }.fillMaxWidth().surface(RoundedCornerShape(24.dp), look.emberWash, shade = false).padding(horizontal = 18.dp, vertical = 15.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) { Txt("Close ${quarter.name}", Type.title, color = look.emberInk); Small("Every target gets an answer, the way every day does", color = look.emberInk) }
            Icon(Icons.ChevronRight, size = 20.dp, color = look.emberInk)
        }
        if (now.isEmpty() && later.isEmpty()) {
            Headline("No goals yet.", "What is this year for?", size = 28)
            Small("Give one goal a number for this quarter and a step to repeat. The step then shows up in your days by itself.", size = 16)
            Pill("Set your first goal", Modifier.fillMaxWidth(), Icons.Plus) { shell.sound.play(Sound.TAP); shell.nav.go(Route.GoalForm()) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { now.forEach { AimRow(it, today) { shell.sound.play(Sound.TAP); shell.nav.go(Route.GoalPage(it.target.id)) } } }
        for ((name, list) in listOf("Later" to later, "Closed" to over)) if (list.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            com.novapixelstudios.resolve.design.Section(name, Modifier.padding(horizontal = 2.dp, vertical = 4.dp))
            list.forEach { AimRow(it, today) { shell.sound.play(Sound.TAP); shell.nav.go(Route.GoalPage(it.target.id)) } }
        }
    }
}

/** How every day of this year ended so far. */
@Composable
fun yearEnds(shell: Shell, today: LocalDate): Map<LocalDate, DayEnd> {
    val from = LocalDate.of(today.year, 1, 1)
    val days by remember(from) { shell.store.days(from, from.plusYears(1)) }.live(emptyList())
    val items by remember(from) { shell.store.items(from, from.plusYears(1)) }.live(emptyList())
    val first by remember { shell.store.firstSigned() }.live(null)
    val settings by shell.graph.settings.flow.live(shell.settings)
    return remember(days, items, first, settings.hours, today) {
        val dayOf = days.associateBy { it.date }
        val itemsOf = items.groupBy { it.day }
        // Days before the app was first used are not anybody's fault.
        val start = maxOf(from, first ?: today)
        generateSequence(start) { it.plusDays(1) }.takeWhile { it <= today }
            .associateWith { Record.mark(it, today, dayOf[it], itemsOf[it].orEmpty(), settings.hours.restsOn(it, dayOf[it])).end }
    }
}

@Composable
private fun YearDial(today: LocalDate, ends: Map<LocalDate, DayEnd>, look: Look, modifier: Modifier) {
    val text = rememberTextMeasurer()
    val style = type(13, 450)
    val total = today.lengthOfYear()
    val quarters = List(4) { Quarter(today.year, it + 1).start.dayOfYear - 1 }
    val resolved = ends.values.count { it == DayEnd.RESOLVED }
    Canvas(modifier.clearAndSetSemantics { contentDescription = "The year as $total marks. $resolved days are resolved, today is day ${today.dayOfYear}." }) {
        val c = center
        val r = size.minDimension / 2
        for (d in 0 until total) {
            val a = d.toFloat() / total * 2 * PI.toFloat() - PI.toFloat() / 2
            val date = LocalDate.ofYearDay(today.year, d + 1)
            val now = date == today
            val end = ends[date]
            val inner = r - (if (now) 18 else if (end != null || d in quarters) 13 else 9).dp.toPx()
            val color = when {
                now -> look.ember
                end == DayEnd.RESOLVED -> look.lime
                end == DayEnd.LEFT_OPEN -> look.ember
                end == DayEnd.REST -> look.ink3
                d in quarters -> look.ink3
                else -> look.track
            }
            drawLine(color, Offset(c.x + inner * cos(a), c.y + inner * sin(a)), Offset(c.x + (r - 2.dp.toPx()) * cos(a), c.y + (r - 2.dp.toPx()) * sin(a)), (if (now) 3.2f else 1.5f).dp.toPx(), StrokeCap.Round)
        }
        val on = Quarter.of(today).number
        for (q in 1..4) {
            val a = (q * 90 - 135) * PI.toFloat() / 180
            val m = text.measure("Q$q", style.copy(fontWeight = androidx.compose.ui.text.font.FontWeight(if (q == on) 560 else 450)))
            val at = r - 34.dp.toPx()
            drawText(m, if (q == on) look.ink else look.ink3, Offset(c.x + at * cos(a) - m.size.width / 2, c.y + at * sin(a) - m.size.height / 2))
        }
    }
}

/** One target: where it is, and where the plan says it should be. */
@Composable
fun AimRow(aim: Aim, today: LocalDate, onClick: () -> Unit) {
    val look = LocalLook.current
    val pace = aim.pace(today)
    val closed = aim.target.state != TargetState.ACTIVE
    val (word, ink, color) = when {
        aim.target.state == TargetState.LANDED -> Triple("Landed", look.limeInk, look.lime)
        aim.target.state == TargetState.ROLLED_OVER -> Triple("Rolled over", look.violetInk, look.violet)
        aim.target.state == TargetState.RELEASED -> Triple("Released", look.ink2, look.ink3)
        today < aim.target.start -> Triple("Not yet", look.ink2, look.ink3)
        pace.state == PaceState.LANDED -> Triple("Landed", look.limeInk, look.lime)
        pace.state == PaceState.SLIPPING -> Triple("Slipping", look.emberInk, look.ember)
        pace.state == PaceState.AHEAD -> Triple("Ahead", look.limeInk, look.lime)
        else -> Triple("On pace", look.limeInk, look.lime)
    }
    Column(
        Modifier.press(onClick = onClick).fillMaxWidth().heightIn(min = 76.dp).surface(RoundedCornerShape(24.dp)).padding(horizontal = 18.dp, vertical = 17.dp), Arrangement.spacedBy(11.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Txt(aim.goal.title, Type.title, Modifier.weight(1f), lines = 1)
            Txt(word, type(14, 550), color = ink)
        }
        Bar((aim.done / aim.target.amount).toFloat(), color, mark = if (closed || today < aim.target.start || pace.state == PaceState.LANDED) null else (pace.expected / aim.target.amount).toFloat())
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Small("${Say.number(aim.done)} of ${Say.number(aim.target.amount)} ${aim.target.unit}", figures = true, lines = 1)
            Small(if (aim.target.end > aim.target.quarter.end) "by ${Say.shortDate(aim.target.end)}" else aim.target.quarter.name)
        }
    }
}

@Composable
fun Swatch(color: Color, size: Dp = 12.dp, modifier: Modifier = Modifier) = Box(modifier.size(size).background(color, androidx.compose.foundation.shape.CircleShape))
