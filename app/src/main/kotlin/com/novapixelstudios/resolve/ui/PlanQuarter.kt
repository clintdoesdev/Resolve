package com.novapixelstudios.resolve.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.SlideBar
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.guide.FirstTime
import com.novapixelstudios.resolve.guide.Guide
import com.novapixelstudios.resolve.guide.spot
import com.novapixelstudios.resolve.planner.Ask
import com.novapixelstudios.resolve.planner.Counts
import com.novapixelstudios.resolve.planner.GoalState
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Rules
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.Step
import com.novapixelstudios.resolve.planner.TargetState
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt

private val Step.live: Boolean get() = !stopped && !finished

/** Until when a new quarter is worth planning, on the pages that lead here. */
const val PLAN_DAYS = 21L

/** The quarter that could be planned now: the next one in the last week, or the one that has just begun. */
fun quarterToPlan(today: LocalDate): Quarter? = Quarter.of(today).let { if (it.closingOn(today)) it.next else if (today < it.start.plusDays(PLAN_DAYS)) it else null }

/** What the goals of a quarter ask for in every week, against the hours there are. The numbers can be changed right here. */
@Composable
fun PlanQuarterPage(quarter: Quarter) {
    InLightOf(quarter)
    val shell = LocalShell.current
    val look = LocalLook.current
    val today = shell.today
    val settings by shell.graph.settings.flow.live(shell.settings)
    val steps by remember { shell.store.steps() }.live(emptyList())
    val usual by remember { shell.store.usual() }.live(emptyMap())
    val aims = shell.aims.filter { it.target.quarter == quarter && it.target.state == TargetState.ACTIVE }.sortedBy { it.target.id }
    val numbers = remember { mutableStateMapOf<Long, Double>() }
    val asks = aims.map { Ask.of(it.target, it.steps, numbers[it.target.id] ?: it.target.amount, it.done, today, usual[it.target.id], settings.hours.restDays) }

    val goals = asks.sumOf { it.minutes }
    val other = steps.filter { it.targetId == null && it.live }.sumOf { it.days.size * it.minutes }
    val free = max(1, settings.freeMinutes * (7 - settings.hours.restDays.size))
    val part = goals / free.toFloat()
    val room = aims.size < Rules.ACTIVE_TARGETS
    // Goals of this year that have no number in this quarter yet.
    val without = shell.aims.filter { it.goal.year == quarter.year && it.goal.state == GoalState.ACTIVE }.groupBy { it.goal.id }.values
        .filter { all -> all.none { it.target.quarter == quarter } && all.none { it.target.state == TargetState.RELEASED } }.map { it.maxBy { a -> a.target.quarter } }

    FirstTime("weeks", Guide.Weeks, ready = goals > 0)
    Page(gap = 16.dp, foot = {
        if (aims.isEmpty()) Pill("Set a goal for ${quarter.name}", Modifier.fillMaxWidth(), Icons.Plus) { shell.nav.go(Route.GoalForm(quarter = quarter.number, year = quarter.year)) }
        else Pill("Sign ${quarter.name}", Modifier.fillMaxWidth()) {
            shell.act {
                if (!shell.did { shell.store.planQuarter(numbers.toMap()) }) return@act
                shell.graph.settings.update { it.copy(seen = it.seen + planKey(quarter)) }
                shell.sound.play(Sound.SIGN)
                shell.haptics.play(Feeling.SIGN)
                shell.nav.start(Route.Goals)
                shell.say("${quarter.name} is signed")
            }
        }
    }) {
        BackBar("Plan ${quarter.name}") { if (room && aims.isNotEmpty()) RoundButton(Icons.Plus, "Add a goal", iconSize = 22.dp) { shell.nav.go(Route.GoalForm(quarter = quarter.number, year = quarter.year)) } }
        when {
            aims.isEmpty() -> Headline("Nothing yet", "for ${quarter.name}")
            goals == 0 -> Headline("${quarter.name} has numbers,", "and no steps yet")
            else -> Headline("${quarter.name} asks for", "${Say.minutes(goals)} a week")
        }
        if (aims.isEmpty()) Small("${Say.date(quarter.start)} to ${Say.date(quarter.end)}. Give one goal a number for it, and a step to repeat.", size = 16)
        else Column(Modifier.spot("weeks").padding(horizontal = 2.dp), Arrangement.spacedBy(9.dp)) {
            Load(part, other / free.toFloat(), if (part + other / free.toFloat() > 1 || part > 1 / 3f) look.ember else look.lime)
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Small(
                    when {
                        goals + other > free -> "More than you have"
                        part > 1 / 3f -> "More than a third of your free hours"
                        else -> "${(part * 100).roundToInt()}% of your free hours"
                    },
                    size = 15, color = if (part > 1 / 3f || goals + other > free) look.emberInk else look.ink2, figures = true,
                )
                Small("${Say.minutes(free)} a week free", size = 15, figures = true)
            }
            if (other > 0) Small("Another ${Say.minutes(other)} repeats every week anyway.", size = 15)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            aims.forEachIndexed { i, aim ->
                val ask = asks[i]
                val scale = remember(aim.target.amount) { Ask.scale(aim.target.amount) }
                val none = aim.steps.none { it.live }
                Card(radius = 28.dp, padding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 14.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Txt(aim.goal.title, Type.title, Modifier.weight(1f), lines = 2)
                        Txt(Say.amount(ask.target.amount, aim.target.unit), Type.title.copy(fontFeatureSettings = "tnum"), lines = 1)
                    }
                    SlideBar(scale.indexOf(ask.target.amount).coerceAtLeast(0), 0..scale.lastIndex step 1, "${aim.goal.title} in ${quarter.name}", say = { Say.amount(scale[it], aim.target.unit) }) {
                        numbers[aim.target.id] = scale[it]
                        shell.haptics.play(Feeling.TICK)
                    }
                    Small(sentence(ask), size = 15, figures = true)
                    if (none) SoftPill("Add a step", Modifier.fillMaxWidth().padding(top = 12.dp), Icons.Plus) { shell.nav.go(Route.StepForm(target = aim.target.id)) }
                }
            }
        }
        if (room && without.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            without.forEach { aim -> GoRow(Icons.Target, aim.goal.title, "Has no number in ${quarter.name} yet") { shell.nav.go(Route.GoalForm(goal = aim.goal.id, quarter = quarter.number, year = quarter.year)) } }
        }
    }
}

/** What one number means for a week, in words. */
private fun sentence(ask: Ask): String {
    val live = ask.steps.filter { it.live }
    val rate = Say.perWeek(if (ask.perWeek > 1) kotlin.math.ceil(ask.perWeek - 1e-9) else ask.perWeek).replaceFirstChar { it.uppercase() }
    val time = if (ask.minutes > 0) ", ${Say.minutes(ask.minutes)}" else ""
    val each = ask.each
    return when {
        ask.perWeek == 0.0 -> "You have it already"
        live.isEmpty() -> "$rate. No step leads to it yet"
        each != null -> "About ${Say.number(max(1.0, kotlin.math.ceil(each - 1e-9)))} each time$time a week"
        live.all { it.counts == Counts.WHEN_FINISHED } -> rate + if (time.isEmpty()) "" else "$time a week"
        else -> rate + time
    }
}

/** How full a week is: the goals first, then what repeats anyway. */
@Composable
private fun Load(goals: Float, other: Float, color: androidx.compose.ui.graphics.Color) {
    val look = LocalLook.current
    val a by animateFloatAsState(goals.coerceIn(0f, 1f), spring(dampingRatio = .75f, stiffness = 260f), label = "goals")
    val b by animateFloatAsState((goals + other).coerceIn(0f, 1f), spring(dampingRatio = .75f, stiffness = 260f), label = "other")
    val now by animateColorAsState(color, label = "load")
    Canvas(Modifier.fillMaxWidth().height(10.dp).clearAndSetSemantics { }) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(look.track, cornerRadius = round)
        if (other > 0) drawRoundRect(look.ink3.copy(alpha = .6f), size = Size(max(size.height, size.width * b), size.height), cornerRadius = round)
        if (goals > 0) drawRoundRect(now, size = Size(max(size.height, size.width * a), size.height), cornerRadius = round)
    }
}
