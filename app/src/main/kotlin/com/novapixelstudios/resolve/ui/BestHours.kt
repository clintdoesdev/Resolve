package com.novapixelstudios.resolve.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Look
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.guide.FirstTime
import com.novapixelstudios.resolve.guide.Guide
import com.novapixelstudios.resolve.planner.BestHours
import com.novapixelstudios.resolve.planner.Better
import com.novapixelstudios.resolve.planner.Hour
import com.novapixelstudios.resolve.planner.Say
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** How far back it looks. Habits from longer ago are not habits any more. */
const val HOURS_BACK = 180L

private fun at(hour: Int) = Say.time(LocalTime.of(hour % 24, 0))

/** "from 09:00 to 11:00", or null when there is too little to go by. */
fun windowSaid(hours: List<Hour>): String? = BestHours.window(hours)?.let { "from ${at(it.first)} to ${at(it.last + 1)}" }

/** When things really get done, hour by hour, and one thing that would do better at another time. */
@Composable
fun BestHoursPage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val calm = LocalCalm.current
    val today = shell.today
    val settings by shell.graph.settings.flow.live(shell.settings)
    val steps by remember { shell.store.steps() }.live(emptyList())
    val items by remember(today) { shell.store.items(today.minusDays(HOURS_BACK), today.plusDays(14)) }.live(null)
    val list = items ?: return
    val hours = remember(list) { BestHours.of(list, shell.graph.now::localAt) }
    val window = remember(hours) { BestHours.window(hours) }
    val better = remember(list, hours, settings.hours) { BestHours.better(list, hours, shell.now, settings.hours) }
    var moved by remember { mutableStateOf<Better?>(null) }
    var on by remember(window) { mutableIntStateOf(window?.maxBy { hours[it].part ?: 0f } ?: 9) }
    val grow = remember { Animatable(if (calm) 1f else 0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(dampingRatio = .72f, stiffness = 38f)) }
    fun turn(hour: Int) { if (hour != on) { on = hour; shell.haptics.play(Feeling.TICK) } }

    Hero(
        bar = { BackBar("Best hours") },
        foot = {
            Box(Modifier.fillMaxWidth()) { if (window == null) Headline("Not enough yet", "to say when") else Headline("You finish most", windowSaid(hours)!!) }
            if (window == null) Small("It takes three hours of the day with three things in each. Every answer you give adds one.", Modifier.fillMaxWidth(), size = 16)
            val now = moved ?: better
            if (now != null) Column(
                Modifier.fillMaxWidth().surface(RoundedCornerShape(30.dp), look.slab).padding(18.dp), Arrangement.spacedBy(14.dp),
            ) {
                val title = now.item.title
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Txt(if (moved != null) "$title is at ${Say.time(now.at)} now" else "$title sits at ${Say.time(now.item.start!!)}", type(18, 550, 1.25f, -.01f), color = look.slabInk)
                    Small("You finish ${outOfTen(now.now)} then, and ${outOfTen(now.then)} at ${Say.time(now.at)}.", size = 15, color = look.slabInk2)
                }
                val step = now.item.stepId?.let { id -> steps.firstOrNull { it.id == id && !it.stopped && it.start != now.at } }
                if (moved == null) Pill("Move it to ${Say.time(now.at)}", Modifier.fillMaxWidth(), height = 54.dp, color = Color.White, ink = Look.Light.ink) {
                    shell.later {
                        if (!shell.did { shell.store.edit(now.item.copy(start = now.at)) }) return@later
                        moved = now
                        shell.glass.shake(.04f)
                        shell.haptics.play(Feeling.LAND)
                    }
                } else if (step != null) Pill("Do that every time", Modifier.fillMaxWidth(), height = 54.dp, color = Color.White, ink = Look.Light.ink) {
                    shell.act { shell.store.save(step.copy(start = now.at)); shell.tick(); shell.say("${step.title} starts at ${Say.time(now.at)} from now on") }
                }
            }
        },
        onTop = { room ->
            val hour = hours[on]
            GlassNumber(at(on), Modifier.middleAt(room.x, room.y).clearAndSetSemantics { }, said(hour), size = (glassOf(room) * .46f).toInt().coerceIn(22, 42), subSize = 13)
        },
    ) { room ->
        val r = glassOf(room)
        val measurer = rememberDrawnText()
        LaunchedEffect(room) { shell.glass.come(room.y, r, Light.LIME, glow = 0f, aura = .25f, x = room.x) }
        Box(
            Modifier.fillMaxSize().drawBehind { dayDial(measurer, look, hours, window ?: IntRange.EMPTY, room.x, room.y, r, grow.value, on) }
                .semantics {
                    contentDescription = "The hours of a day"
                    stateDescription = "${at(on)}, ${said(hours[on])}"
                    progressBarRangeInfo = ProgressBarRangeInfo(on.toFloat(), 0f..23f, 22)
                    setProgress { turn(it.roundToInt().coerceIn(0, 23)); true }
                }
                .pointerInput(room) {
                    fun hourAt(p: Offset) = ((atan2(p.y / density - room.y, p.x / density - room.x) + PI / 2) / (2 * PI) * 24).roundToInt().mod(24)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (hypot(down.position.x / density - room.x, down.position.y / density - room.y) > r * 1.9f) return@awaitEachGesture
                        turn(hourAt(down.position))
                        down.consume()
                        drag(down.id) { turn(hourAt(it.position)); it.consume() }
                    }
                },
        )
    }
    FirstTime("hours", Guide.Hours, ready = window != null)
}

private fun glassOf(room: Room): Float = min(min(room.width, 480f) * .22f, room.height * .27f)
private fun said(hour: Hour): String = if (hour.all == 0) "nothing yet" else "${hour.done} of ${hour.all} done"
private fun outOfTen(hour: Hour): String = when (val n = ((hour.part ?: 0f) * 10).roundToInt()) { 0 -> "almost nothing"; 10 -> "nearly all of it"; else -> "$n in 10" }
