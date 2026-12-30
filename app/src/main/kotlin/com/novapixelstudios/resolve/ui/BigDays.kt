package com.novapixelstudios.resolve.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Field
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Label
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Look
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Sheet
import com.novapixelstudios.resolve.design.SlideBar
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.glassBall
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.guide.FirstTime
import com.novapixelstudios.resolve.guide.Guide
import com.novapixelstudios.resolve.planner.BigDay
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.State
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How many of them are drawn as glass. The others are in the list. */
private const val BALLS = 5

/** Where one of the balls is, in dp from the top left of the screen. */
@Stable
private class Place(x: Float, y: Float) {
    val x = Animatable(x)
    val y = Animatable(y)
    val r = Animatable(0f)
}

private data class Point(val x: Float, val y: Float, val r: Float)

/** The chosen one is big and low, and the others get smaller the further away they are. */
private fun Room.point(i: Int): Point {
    val r = min(min(width, 480f) * .28f, height * .31f)
    val w = min(width, 520f)
    val left = x - w / 2
    return when (i) {
        0 -> Point(x - w * .05f, bottom - r - height * .06f, r)
        1 -> Point(left + w * .82f, top + height * .24f, r * .44f)
        2 -> Point(left + w * .52f, top + height * .13f, r * .31f)
        3 -> Point(left + w * .19f, top + height * .16f, r * .23f)
        else -> Point(left + w * .11f, top + height * .44f, r * .17f)
    }
}

/** How much of the ring is lit: it closes in the last two months. */
private fun lit(days: Int): Float = (1 - days / 120f).coerceIn(.06f, 1f)

/** Dates that everything leads up to. The nearer one is, the bigger its glass, and the work before it can be planned here. */
@Composable
fun BigDaysPage(first: Long?) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val calm = LocalCalm.current
    val today = shell.today
    val all by remember { shell.store.bigDays() }.live(null)
    val prep by remember { shell.store.prep() }.live(emptyMap())
    val list = (all ?: return).filter { it.date >= today }.sortedBy { it.date }
    var chosen by rememberSaveable { mutableStateOf(first) }
    val on = list.firstOrNull { it.id == chosen } ?: list.firstOrNull()
    var showAll by remember { mutableStateOf(false) }
    // The nearest ones are drawn. The chosen one always is.
    val shown = (listOfNotNull(on) + list.filter { it.id != on?.id }).take(BALLS)
    val places = remember { HashMap<Long, Place>() }

    Hero(
        bar = { BackBar("Big days") { if (list.isNotEmpty()) RoundButton(Icons.Plus, "Add a big day", iconSize = 22.dp) { shell.nav.go(Route.BigDayForm()) } } },
        least = 260.dp,
        foot = {
            if (on == null) Caption("Nothing big ahead", "An exam, a launch, a race. It comes closer as glass, and you plan the work before it.", size = 30)
            else {
                Caption(on.title, dateSaid(on, today), Modifier.press("Change ${on.title}") { shell.nav.go(Route.BigDayForm(on.id)) }, size = 30)
                Work(on, prep[on.id].orEmpty(), today)
                if (list.size > BALLS) SoftPill("All ${list.size} big days", Modifier.fillMaxWidth()) { showAll = true }
            }
        },
        button = if (on == null) { { Pill("Add the first one", Modifier.fillMaxWidth(), Icons.Plus) { shell.nav.go(Route.BigDayForm()) } } } else null,
        onTop = { room ->
            if (on != null) {
                val p = room.point(0)
                val days = on.daysTo(today)
                GlassNumber(if (days == 0) "Today" else "$days", Modifier.middleAt(p.x, p.y).clearAndSetSemantics { }, if (days == 0) "" else if (days == 1) "day" else "days", size = (p.r * if (days == 0) .42f else .62f).toInt().coerceIn(26, 70))
                shown.drop(1).forEachIndexed { i, day ->
                    key(day.id) {
                        val q = room.point(i + 1)
                        Column(
                            Modifier.middleAt(q.x, if (room.height > 300) q.y + 11 else q.y).press("${day.title}, ${nearSaid(day.daysTo(today)).lowercase()}") { shell.tick(); chosen = day.id }.padding(horizontal = 6.dp),
                            Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.size(max(44f, q.r * 2).dp), Alignment.Center) { Txt("${day.daysTo(today)}", type((q.r * .64f).toInt().coerceIn(13, 30), if (q.r > 30) 400 else 560, 1f, figures = true).inGlass()) }
                            // Where there is little room, the numbers alone say enough. The names are one tap away.
                            if (room.height > 300) Txt(day.title, type(13).inGlass(), Modifier.widthIn(max = 104.dp), look.ink2, TextAlign.Center, lines = 1)
                        }
                    }
                }
            }
        },
    ) { room ->
        val main = room.point(0)
        var last by remember { mutableStateOf<Long?>(null) }
        LaunchedEffect(room, on?.id, list.size) {
            val days = on?.daysTo(today) ?: 60
            val from = on?.id?.let(places::get)
            val before = last?.takeIf { it != on?.id }
            if (from != null && before != null && !calm) {
                // The small ball grows into the big glass, and the big one shrinks to its place.
                places.getOrPut(before) { Place(main.x, main.y) }.apply { x.snapTo(shell.glass.lens.x); y.snapTo(shell.glass.lens.y); r.snapTo(shell.glass.lens.r) }
                shell.glass.jump(from.x.value, from.y.value, from.r.value)
            }
            if (on != null) places.remove(on.id)
            last = on?.id
            shell.glass.come(main.y, main.r, arc = if (on == null) 0f else lit(days), glow = if (on == null) .2f else .9f, aura = .7f, x = main.x, sweep = before == null)
            shown.drop(1).forEachIndexed { i, day ->
                val p = room.point(i + 1)
                val place = places.getOrPut(day.id) { Place(p.x, p.y - 26) }
                if (calm) { place.x.snapTo(p.x); place.y.snapTo(p.y); place.r.snapTo(p.r) } else {
                    val way = spring<Float>(dampingRatio = .78f, stiffness = 60f)
                    launch { place.x.animateTo(p.x, way) }
                    launch { place.y.animateTo(p.y, way) }
                    launch { place.r.animateTo(p.r, way) }
                }
            }
        }
        val light = look.accent.light
        Box(Modifier.fillMaxSize().drawBehind {
            for (day in shown.drop(1)) places[day.id]?.let { p -> if (p.r.value > 2) glassBall(p.x.value, p.y.value, p.r.value, light, lit(day.daysTo(today)), .7f, 1f, look.dark, aura = .25f) }
        })
    }
    FirstTime("big-days", Guide.Near, ready = list.size > 1)
    if (showAll) Sheet({ showAll = false }, "Big days") {
        list.forEach { day -> Field(null, day.title, Modifier.fillMaxWidth(), value = nearSaid(day.daysTo(today))) { shell.tick(); chosen = day.id; showAll = false } }
    }
}

fun nearSaid(days: Int): String = when (days) { 0 -> "Today"; 1 -> "Tomorrow"; else -> "In $days days" }

private fun dateSaid(day: BigDay, today: LocalDate): String = Say.longDate(day.date) + if (day.date.year != today.year) " ${day.date.year}" else ""

/** The work before a big day: how much of it is planned, and the button that plans the rest. */
@Composable
private fun Work(day: BigDay, items: List<Item>, today: LocalDate) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val done = items.count { it.state == State.DONE }
    val open = items.count { !it.state.answered }
    val left = (day.blocks - done).coerceAtLeast(0)
    val missing = (left - open).coerceAtLeast(0)
    val room = day.daysTo(today) > 1
    val words = @Composable { it: Modifier ->
        Column(it, Arrangement.spacedBy(3.dp)) {
            Txt(
                when { day.blocks == 0 -> "No work planned before it"; left == 0 -> "All of it is done"; else -> "${Say.things(left, "block")} left" },
                Type.title, color = look.slabInk,
            )
            Small(
                when {
                    day.blocks == 0 -> "Say how much it needs."
                    left == 0 -> "${Say.things(done, "block")} of ${Say.minutes(day.minutes)}."
                    missing == 0 -> "${Say.minutes(day.minutes)} each. ${if (open == 1) "It is planned" else "All are planned"}."
                    open == 0 -> "${Say.minutes(day.minutes)} each. None is planned yet."
                    else -> "${Say.minutes(day.minutes)} each. ${Say.count(open)} ${if (open == 1) "is" else "are"} planned."
                },
                size = 14, color = look.slabInk2,
            )
        }
    }
    val button = @Composable { it: Modifier ->
        if (missing > 0 && room) Pill("Plan them", it, height = 48.dp, color = Color.White, ink = Look.Light.ink) {
            shell.act {
                val days = shell.store.prepare(day.id)
                shell.haptics.play(Feeling.LAND)
                shell.say(if (days.isEmpty()) "There is no free day left before it" else if (days.size == 1) "One block, on ${Say.near(days[0], today)}" else "${Say.count(days.size)} blocks, the first one ${Say.near(days[0], today)}")
            }
        } else if (day.blocks == 0) Pill("Add work", it, height = 48.dp, color = Color.White, ink = Look.Light.ink) { shell.nav.go(Route.BigDayForm(day.id)) }
    }
    val box = Modifier.fillMaxWidth().surface(RoundedCornerShape(28.dp), look.slab).padding(horizontal = 18.dp, vertical = 16.dp)
    // With large text there is no room for the two next to each other.
    if (LocalDensity.current.fontScale > 1.2f) Column(box, Arrangement.spacedBy(12.dp)) { words(Modifier); button(Modifier.fillMaxWidth()) }
    else Row(box, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { words(Modifier.weight(1f)); button(Modifier) }
}

/** One big day: what it is, when, and how much work it takes to be ready. */
@Composable
fun BigDayFormPage(id: Long?) {
    val shell = LocalShell.current
    val today = shell.today
    var old by remember { mutableStateOf<BigDay?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    var blocks by rememberSaveable { mutableIntStateOf(4) }
    var minutes by rememberSaveable { mutableIntStateOf(60) }
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        if (id == null) return@LaunchedEffect
        val day = shell.store.bigDays().first().firstOrNull { it.id == id } ?: return@LaunchedEffect shell.nav.back()
        old = day; title = day.title; date = day.date; blocks = day.blocks; minutes = day.minutes
    }
    Page(gap = 16.dp, foot = {
        Pill(if (id == null) "Add it" else "Save", Modifier.fillMaxWidth(), enabled = title.isNotBlank() && date != null) {
            shell.later {
                var made = 0L
                if (!shell.did { made = shell.store.save(BigDay(old?.id ?: 0, title.trim(), date!!, blocks, minutes)) }) return@later
                shell.tick()
                if (id == null) shell.nav.swap(Route.BigDays(made)) else shell.nav.back()
            }
        }
    }) {
        BackBar(if (id == null) "New big day" else "Change big day", close = true) {
            if (id != null) RoundButton(Icons.Trash, "Delete it", iconSize = 20.dp) {
                shell.later {
                    if (!shell.did { shell.store.deleteBigDay(id) }) return@later
                    shell.tick()
                    shell.nav.back()
                    shell.say("Deleted. What was planned on signed days stays")
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("What")
            BoxedLine(title, "Networks exam", focus = id == null, label = "What is the big day") { title = it }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("When")
            Field(Icons.Calendar, date?.let(Say::longDate) ?: "Pick the day", Modifier.fillMaxWidth(), value = date?.let { nearSaid(java.time.temporal.ChronoUnit.DAYS.between(today, it).toInt()) }, label = "Day", arrow = date == null) { picking = true }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Work before it")
            Card(radius = 28.dp, padding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 12.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Txt("How many times", Type.title); Txt(if (blocks == 0) "None" else "$blocks", Type.title) }
                SlideBar(blocks, 0..24 step 1, "How many times", say = { if (it == 0) "None" else times(it) }) { blocks = it; shell.haptics.play(Feeling.TICK) }
                if (blocks > 0) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween) { Txt("Each takes", Type.title); Txt(Say.minutes(minutes), Type.title) }
                    SlideBar(minutes.coerceIn(15, 240), 15..240 step 15, "Each takes", say = Say::minutes) { minutes = it; shell.haptics.play(Feeling.TICK) }
                }
            }
            if (blocks > 0) Small("That is ${Say.minutes(blocks * minutes)}. One tap spreads it over the days that have room.", Modifier.padding(horizontal = 4.dp), size = 15)
        }
    }
    if (picking) DateSheet("When is it?", date, today, onClose = { picking = false }) { date = it; picking = false }
}
