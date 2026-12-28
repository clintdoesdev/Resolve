package com.novapixelstudios.resolve.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.data.Aim
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.Section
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
import com.novapixelstudios.resolve.planner.Pace
import com.novapixelstudios.resolve.planner.PaceState
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.Way
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.max

/** A line to the date, and three ways to get there. Picking one changes the plan. */
@Composable
fun ReviewPage(id: Long) {
    val shell = LocalShell.current
    val today = shell.today
    val aim = shell.aims.firstOrNull { it.target.id == id } ?: return
    val pace = aim.pace(today)
    val gains by remember(id) { shell.store.gains() }.live(emptyList())
    val mine = gains.filter { it.targetId == id }.sortedBy { it.day }.map { LocalDate.ofEpochDay(it.day) to it.amount }
    val slipping = pace.state == PaceState.SLIPPING
    val ways = if (slipping) pace.ways() else emptyList()
    var pick by remember(ways.size) { mutableIntStateOf(0) }
    val way = ways.getOrNull(pick)
    val unit = aim.target.unit

    Page(gap = 16.dp, foot = way?.let { w ->
        {
            Pill(
                when (w) {
                    is Way.TakeLonger -> "Move the date to ${Say.date(w.by)}"
                    is Way.AimLower -> "Aim for ${Say.amount(w.amount, unit).replaceFirstChar { it.lowercase() }}"
                    is Way.DoMore -> "Plan ${plan(w.perWeek, unit)}"
                },
                Modifier.fillMaxWidth(),
            ) {
                shell.act {
                    shell.store.take(id, w)
                    shell.sound.play(Sound.SETTLE)
                    shell.nav.back()
                    shell.say(
                        when (w) {
                            is Way.TakeLonger -> "The new date is ${Say.date(w.by)}"
                            is Way.AimLower -> "The target is ${Say.amount(w.amount, unit).replaceFirstChar { it.lowercase() }} now"
                            is Way.DoMore -> "Your steps are planned again"
                        },
                    )
                }
            }
        }
    }) {
        BackBar(aim.goal.title)
        val behind = ceil(pace.behind - .05).toInt()
        Headline(
            "${Say.number(aim.done)} $unit done,",
            when (pace.state) {
                PaceState.SLIPPING -> "${Say.number(max(1, behind).toDouble())} behind the plan"
                PaceState.AHEAD -> "${Say.number(kotlin.math.floor(aim.done - pace.expected).coerceAtLeast(1.0))} ahead of the plan"
                PaceState.LANDED -> "the target is reached"
                PaceState.ON_PACE -> "right on the plan"
            },
        )
        Card(padding = PaddingValues(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 14.dp)) { Chart(aim, pace, mine, ways, way) }
        if (ways.isNotEmpty()) Column(Modifier.spot("ways"), Arrangement.spacedBy(8.dp)) {
            Section("What gives?", Modifier.padding(horizontal = 2.dp, vertical = 4.dp))
            ways.forEachIndexed { i, w ->
                val (name, says) = when (w) {
                    is Way.DoMore -> "Do more" to "${Say.perWeek(w.perWeek)}, all ${Say.number(pace.amount)} by ${Say.date(w.by)}"
                    is Way.TakeLonger -> "Take longer" to "${Say.perWeek(w.perWeek)}, all ${Say.number(pace.amount)} by ${Say.date(w.by)}"
                    is Way.AimLower -> "Aim lower" to "${Say.perWeek(w.perWeek)}, ${Say.number(w.amount)} by ${Say.date(w.by)}"
                }
                Option(name, says.replaceFirstChar { it.uppercase() }, i == pick) { shell.sound.tick(); pick = i }
            }
        } else {
            Small(
                when {
                    pace.state == PaceState.LANDED -> "Nothing more is needed. What you add from here still counts."
                    pace.weeksLeft <= 0 -> "The quarter is over. Close it with an answer."
                    else -> "${Say.perWeek(if (pace.needed > 1) ceil(pace.needed - 1e-9) else pace.needed).replaceFirstChar { it.uppercase() }} from here keeps ${Say.date(pace.end)}."
                },
                Modifier.padding(horizontal = 4.dp), size = 16,
            )
        }
    }
    FirstTime("ways", Guide.Pacing, ready = ways.isNotEmpty())
}

/** "4 runs a week", "one case study every 2 weeks". */
private fun plan(perWeek: Double, unit: String): String =
    if (perWeek >= .95) "${Say.number(perWeek)} $unit a week" else Say.perWeek(perWeek)

@Composable
private fun Option(title: String, sub: String, on: Boolean, onClick: () -> Unit) {
    val look = LocalLook.current
    val width by animateFloatAsState(if (on) 8f else 1.75f, label = "option")
    Row(
        Modifier.press(role = Role.RadioButton, state = if (on) "Chosen" else null, onClick = onClick).fillMaxWidth().heightIn(min = 72.dp).surface(RoundedCornerShape(24.dp)).padding(horizontal = 18.dp, vertical = 14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(title, Type.title); Small(sub, figures = true) }
        Box(Modifier.size(26.dp).border(width.dp, if (on) look.ember else look.ink3, CircleShape))
    }
}

/** What was done, what was planned, and where the picked way ends. */
@Composable
private fun Chart(aim: Aim, pace: Pace, gains: List<Pair<LocalDate, Double>>, ways: List<Way>, way: Way?) {
    val look = LocalLook.current
    val text = rememberTextMeasurer()
    val style = type(13)
    val from = pace.start
    val last = ways.filterIsInstance<Way.TakeLonger>().firstOrNull()?.by ?: pace.end
    val days = max(1L, ChronoUnit.DAYS.between(from, last)).toFloat()
    val top = max(pace.amount, aim.done).toFloat() * 1.05f
    val goalY by animateFloatAsState(((way as? Way.AimLower)?.amount ?: pace.amount).toFloat(), tween(500), label = "goal")
    val goalX by animateFloatAsState(ChronoUnit.DAYS.between(from, way?.by ?: pace.end).toFloat(), tween(500), label = "date")
    var sum = 0.0
    val points = buildList {
        add(0f to 0f)
        gains.groupBy { it.first }.toSortedMap().forEach { (day, all) ->
            sum += all.sumOf { it.second }
            add(ChronoUnit.DAYS.between(from, day).toFloat().coerceAtLeast(0f) to sum.toFloat())
        }
        add(ChronoUnit.DAYS.between(from, pace.today).toFloat().coerceIn(0f, days) to aim.done.toFloat())
    }
    val said = "${Say.number(aim.done)} of ${Say.number(pace.amount)} ${aim.target.unit} done, against ${Say.number(pace.expected)} planned by today."
    Canvas(Modifier.fillMaxWidth().height(174.dp).clearAndSetSemantics { contentDescription = said }) {
        val h = 150.dp.toPx()
        val w = size.width
        fun at(day: Float, value: Float) = Offset(day / days * w, h - value / top * (h - 6.dp.toPx()))
        val end = ChronoUnit.DAYS.between(from, pace.end).toFloat()
        drawLine(look.line, Offset(0f, h), Offset(w, h), 1.5.dp.toPx())
        drawLine(look.line, Offset(at(end, 0f).x, 0f), Offset(at(end, 0f).x, h), 1.5.dp.toPx())
        drawLine(look.ink3, at(0f, 0f), at(end, pace.amount.toFloat()), 1.75.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx())))
        val now = at(points.last().first, points.last().second)
        if (way != null) {
            drawLine(look.ember, now, at(goalX, goalY), 2.5.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 6.dp.toPx())))
            drawCircle(look.ember, 5.dp.toPx(), at(goalX, goalY), style = Stroke(2.5.dp.toPx()))
        }
        val color = if (pace.state == PaceState.SLIPPING) look.ember else look.lime
        val path = Path().apply { points.forEachIndexed { i, (d, v) -> at(d, v).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
        drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color, 6.dp.toPx(), now)
        // The dates under the line, as long as they do not touch.
        val a = text.measure(Say.shortDate(from), style)
        val b = text.measure(Say.shortDate(pace.end), style)
        val y = h + 7.dp.toPx()
        drawText(a, look.ink2, Offset(0f, y))
        val bx = (at(end, 0f).x - b.size.width / 2).coerceIn(a.size.width + 8.dp.toPx(), w - b.size.width)
        drawText(b, look.ink2, Offset(bx, y))
        if (last > pace.end) text.measure(Say.shortDate(last), style).let { c -> if (w - c.size.width > bx + b.size.width + 8.dp.toPx()) drawText(c, look.ink2, Offset(w - c.size.width, y)) }
    }
}
