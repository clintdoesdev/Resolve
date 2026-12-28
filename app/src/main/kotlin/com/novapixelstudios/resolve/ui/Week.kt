package com.novapixelstudios.resolve.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.data.Aim
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Gauge
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.Section
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.DayEnd
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Record
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.State
import com.novapixelstudios.resolve.planner.TargetState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
fun weekNumber(date: LocalDate): Int = date.get(WeekFields.ISO.weekOfWeekBasedYear())

/** A target gets its answer in its last seven days, or as soon as they are over. */
fun closes(aim: Aim, today: LocalDate): Boolean = aim.target.state == TargetState.ACTIVE && today >= aim.target.end.minusDays(6)

/** Fifteen minutes on a Sunday: what happened, which goals slip, and what the next week looks like. */
@Composable
fun WeekPage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val today = shell.today
    val monday = weekStart(today)
    val items by remember(monday) { shell.store.items(monday, monday.plusDays(6)) }.live(null)
    val days by remember(monday) { shell.store.days(monday, monday.plusDays(6)) }.live(emptyList())
    val steps by remember { shell.store.steps() }.live(emptyList())
    val ahead by remember(monday) { shell.store.items(monday.plusDays(7), monday.plusDays(13)) }.live(emptyList())
    val list = items ?: return
    val past = list.filter { it.day <= today }
    val done = past.count { it.state == State.DONE }
    val moved = past.count { it.state == State.MOVED || it.state == State.DROPPED }
    val open = past.count { !it.state.answered }
    val closing = shell.aims.filter { closes(it, today) }
    val quarter = closing.minOfOrNull { it.target.quarter } ?: Quarter.of(today)
    val closed = shell.aims.filter { it.target.quarter == quarter && it.target.state != TargetState.ACTIVE }

    Page(gap = 18.dp, foot = {
        Pill("Done with this week", Modifier.fillMaxWidth(), enabled = closing.isEmpty()) {
            shell.graph.settings.update { it.copy(reviewed = monday) }
            shell.sound.play(Sound.SETTLE)
            shell.nav.back()
        }
        if (closing.isNotEmpty()) Small("${Say.things(closing.size, "target")} still ${if (closing.size == 1) "needs" else "need"} an answer")
    }) {
        BackBar("Week ${weekNumber(today)}")
        if (past.isEmpty()) Headline("Nothing on", "this week yet") else Headline("${Say.count(done)} done,", if (open > 0) "${Say.count(open).lowercase()} still open" else if (moved > 0) "${Say.count(moved).lowercase()} moved or dropped" else "nothing moved")

        if (past.isNotEmpty()) Card(radius = 30.dp, padding = PaddingValues(18.dp), gap = 18.dp) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                val score = Record.score(past)
                Gauge(78.dp, (score ?: 0) / 100f, 7.dp, look.lime) { Txt(if (score == null) "–" else "$score%", type(19, 560, 1.1f, figures = true)) }
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Txt("Of what you signed", Type.title)
                    val why = Record.reasons(past).take(2).joinToString(", ") { (r, n) -> "${Say.reason(r).lowercase()} ${if (n == 1) "once" else if (n == 2) "twice" else "$n times"}" }
                    Small(if (why.isEmpty()) "Nothing had to move." else "Moved because: $why.", size = 15)
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                for (i in 0L..6L) {
                    val d = monday.plusDays(i)
                    val day = days.firstOrNull { it.date == d }
                    val mark = Record.mark(d, today, day, list.filter { it.day == d }, shell.settings.hours.restsOn(d, day))
                    Column(Modifier.clearAndSetSemantics { contentDescription = "${Say.weekday(d)}, ${mark.end.said}" }, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                        DayDot(mark.end, 24)
                        Small(d.dayOfWeek.name.take(1), size = 13)
                    }
                }
            }
        }

        if (closing.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Section("Close ${quarter.name}", Modifier.padding(horizontal = 2.dp, vertical = 4.dp))
            closing.forEach { Closing(shell, it, last = closing.size == 1, landed = closed.any { c -> c.target.state == TargetState.LANDED }) }
        }
        if (closing.isEmpty() && closed.isNotEmpty() && today >= quarter.end.minusDays(6)) ShareQuarter(shell, quarter)

        val live = shell.aims.filter { it.target.state == TargetState.ACTIVE && it !in closing && it.target.start <= today }
        if (live.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Section("Goals", Modifier.padding(horizontal = 2.dp, vertical = 4.dp))
            live.forEach { AimRow(it, today) { shell.sound.play(Sound.TAP); shell.nav.go(Route.Review(it.target.id)) } }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Section("Next week", Modifier.padding(horizontal = 2.dp, vertical = 4.dp))
            val next = List(7) { monday.plusDays(7L + it) }
            val load = next.map { d ->
                val there = ahead.filter { it.day == d && !it.state.answered }
                if (shell.settings.hours.restsOn(d)) there.sumOf { it.minutes } else there.sumOf { it.minutes } + steps.filter { s -> s.runsOn(d) && there.none { it.stepId == s.id } }.sumOf { it.minutes }
            }
            val free = shell.settings.freeMinutes
            Card(padding = PaddingValues(18.dp), gap = 14.dp) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
                    val top = maxOf(free, load.max()).coerceAtLeast(1)
                    next.forEachIndexed { i, d ->
                        Column(
                            Modifier.weight(1f).press("${Say.weekday(d)}, ${if (load[i] == 0) "nothing planned" else Say.minutes(load[i])}") { shell.sound.play(Sound.TAP); shell.calendarDay = d; shell.nav.start(Route.Calendar) },
                            Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(10.dp)).background(look.track), Alignment.BottomCenter) {
                                Box(Modifier.fillMaxWidth().height((96 * load[i] / top).dp).background(if (load[i] > free) look.ember else look.ink2))
                            }
                            Small(d.dayOfWeek.name.take(1), size = 13)
                        }
                    }
                }
                val over = next.indices.filter { load[it] > free }
                Small(
                    when {
                        load.all { it == 0 } -> "Nothing is planned yet. Steps fill the week by themselves."
                        over.isEmpty() -> "${Say.minutes(load.sum())} planned. Every day fits in ${Say.minutes(free)}."
                        else -> "${over.joinToString(" and ") { Say.weekday(next[it]) }} ${if (over.size == 1) "has" else "have"} more than ${Say.minutes(free)}."
                    },
                    size = 15, color = if (over.isEmpty()) look.ink2 else look.emberInk,
                )
            }
        }
    }
}

/** One target and its three answers. */
@Composable
private fun Closing(shell: Shell, aim: Aim, last: Boolean, landed: Boolean) {
    val look = LocalLook.current
    val reached = aim.done >= aim.target.amount
    val left = aim.target.amount - aim.done
    fun close(what: suspend () -> Unit, good: Boolean, says: String) {
        shell.act {
            what()
            // The long chord is only for a quarter that is closed with something to show for it.
            shell.sound.play(if (last && (good || landed)) Sound.QUARTER_LANDED else if (good) Sound.DONE_MUST else Sound.MOVED)
            shell.say(says)
        }
    }
    Card(radius = 30.dp, padding = PaddingValues(18.dp), gap = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Txt(aim.goal.title, type(21, 560, 1.15f, -.01f))
            Small("${Say.number(aim.done)} of ${Say.number(aim.target.amount)} ${aim.target.unit}${if (reached) ". It landed." else ", ${Say.number(left)} short."}", size = 15, figures = true)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            if (reached) Answer(Icons.Check, "Landed", look.limeWash, look.limeInk) { close({ shell.store.close(aim.target.id, TargetState.LANDED) }, true, "${aim.goal.title} landed") }
            else Answer(Icons.ArrowRight, "Roll over", look.violetWash, look.violetInk) { close({ shell.store.rollOver(aim.target.id) }, false, "${Say.number(left)} ${aim.target.unit} go into ${aim.target.quarter.next.name}") }
            Answer(Icons.Close, "Release", look.card2, look.ink) { close({ shell.store.close(aim.target.id, TargetState.RELEASED) }, false, "${aim.goal.title} is released") }
        }
    }
}

@Composable
private fun RowScope.Answer(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, wash: Color, ink: Color, onClick: () -> Unit) = Row(
    Modifier.weight(1f).press(onClick = onClick).heightIn(min = 54.dp).clip(CircleShape).background(wash).padding(horizontal = 12.dp),
    Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
) {
    Icon(icon, size = 19.dp, color = ink)
    Txt(text, type(16, 550), color = ink, lines = 1)
}

/** The quarter as a picture, ready to post. */
@Composable
fun ShareQuarter(shell: Shell, quarter: Quarter) {
    val context = LocalContext.current
    val ends = yearEnds(shell, minOf(shell.today, quarter.end))
    val aims = shell.aims.filter { it.target.quarter == quarter }
    val card by produceState<Bitmap?>(null, ends, aims) { if (ends.isNotEmpty()) value = withContext(Dispatchers.Default) { QuarterCard.draw(context, quarter, ends, aims) } }
    val picture = card ?: return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Section("${quarter.name} on one card", Modifier.padding(horizontal = 2.dp, vertical = 4.dp))
        Image(picture.asImageBitmap(), "${quarter.name} ${quarter.year}: ${ends.values.count { it == DayEnd.RESOLVED }} days resolved", Modifier.fillMaxWidth().aspectRatio(picture.width.toFloat() / picture.height).clip(RoundedCornerShape(30.dp)))
        SoftPill("Share it", Modifier.fillMaxWidth(), Icons.Share) { shell.sound.play(Sound.TAP); shell.act { withContext(Dispatchers.IO) { QuarterCard.share(context, picture, quarter) } } }
    }
}

val DayEnd.said: String
    get() = when (this) {
        DayEnd.RESOLVED -> "resolved"
        DayEnd.LEFT_OPEN -> "left open"
        DayEnd.REST -> "rest"
        DayEnd.TODAY -> "still open"
        DayEnd.NOT_SIGNED -> "not signed"
        DayEnd.AHEAD -> "ahead"
    }

/** How a day ended, as one dot. The shapes differ too, so nobody has to tell lime from ember. */
@Composable
fun DayDot(end: DayEnd, size: Int = 28) {
    val look = LocalLook.current
    Box(Modifier.size(size.dp), Alignment.Center) {
        when (end) {
            DayEnd.RESOLVED -> Box(Modifier.size(size.dp).background(look.lime, CircleShape))
            DayEnd.LEFT_OPEN -> androidx.compose.foundation.Canvas(Modifier.size(size.dp)) { drawCircle(look.ember, (size.dp.toPx() - 2.5.dp.toPx()) / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx())) }
            DayEnd.REST -> Box(Modifier.size((size * .32f).dp).background(look.ink3, CircleShape))
            DayEnd.TODAY -> Box(Modifier.size(size.dp).background(look.ink, CircleShape))
            DayEnd.NOT_SIGNED -> Box(Modifier.width((size * .36f).dp).height(2.dp).background(look.ink3, CircleShape))
            DayEnd.AHEAD -> Box(Modifier.size(6.dp).background(look.track, CircleShape))
        }
    }
}
