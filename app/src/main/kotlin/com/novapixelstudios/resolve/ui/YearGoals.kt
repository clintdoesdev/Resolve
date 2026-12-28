package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.data.Aim
import com.novapixelstudios.resolve.design.Bowl
import com.novapixelstudios.resolve.design.BowlLayer
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.lightArc
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.GoalState
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.TargetState
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A year is signed for three things at most. More than that is a wish list. */
const val YEAR_FOR = 3

/** Something a year could be for: a goal it has already, or one of the year before that can come along. */
private class Wish(val goal: Long, val title: String, val sub: String, val old: Boolean, val icon: Int)

private fun wishes(aims: List<Aim>, year: Int): List<Wish> {
    val mine = aims.filter { it.goal.year == year && it.goal.state == GoalState.ACTIVE }.groupBy { it.goal.id }.values
        .map { of -> of.minBy { it.target.quarter }.let { Wish(it.goal.id, it.goal.title, "${it.target.title} in ${it.target.quarter.name}", false, 0) } }
    val names = aims.filter { it.goal.year == year }.map { it.goal.title }.toSet()
    val before = aims.filter { it.goal.year == year - 1 && it.goal.state != GoalState.RELEASED && it.goal.title !in names && it.target.state != TargetState.RELEASED }.groupBy { it.goal.id }.values
        .map { of -> of.maxBy { it.target.quarter }.let { Wish(it.goal.id, it.goal.title, "From ${year - 1}: ${Say.number(it.done)} of ${Say.number(it.target.amount)} ${it.target.unit}", true, 0) } }
    return (mine + before).mapIndexed { i, w -> Wish(w.goal, w.title, w.sub, w.old, i) }
}

private fun howMany(n: Int): String = if (n == 0) "Nothing yet" else Say.things(n)

/** Choosing what a year is for. Every choice falls into the glass. */
@Composable
fun YearGoalsPage(year: Int) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val calm = LocalCalm.current
    val list = remember(shell.aims, year) { wishes(shell.aims, year) }
    val chosen = remember { mutableStateMapOf<Long, Boolean>() }
    fun on(w: Wish) = chosen[w.goal] ?: !w.old
    val picked = list.filter(::on)
    val note by remember(year) { shell.store.year(year) }.live(null)
    val bowl = remember { Bowl(calm) { hit -> if (hit > .3f) shell.haptics.play(Feeling.TICK); shell.glass.shake(.05f * hit) } }
    val signed = note?.signed == true
    val fits = picked.size in 1..YEAR_FOR

    Hero(
        bar = { BackBar("$year") { RoundButton(Icons.Plus, "Write your own", iconSize = 22.dp) { shell.nav.go(Route.GoalForm(year = year)) } } },
        gap = 16.dp,
        foot = {
            Headline(howMany(picked.size), "for $year", Modifier.fillMaxWidth())
            if (list.isEmpty()) Small("Give it one goal, with a number for its first quarter and a step to repeat. The step then shows up in your days by itself.", Modifier.fillMaxWidth(), size = 16)
            if (picked.size > YEAR_FOR) Small("Three at most. Take one out, and it waits in the record.", Modifier.fillMaxWidth(), size = 16, color = look.emberInk)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (w in list) {
                    val yes = on(w)
                    Row(
                        Modifier.press(role = Role.Checkbox, state = if (yes) "On" else "Off") {
                            if (!yes && picked.size >= YEAR_FOR) { shell.haptics.play(Feeling.PASS); shell.say("Three is the limit. Take one out first") }
                            else { shell.tick(); chosen[w.goal] = !yes }
                        }.fillMaxWidth().heightIn(min = 66.dp).surface(RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 11.dp),
                        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(28.dp).then(if (yes) Modifier.background(look.solid, CircleShape) else Modifier.border(1.75.dp, look.ink3, CircleShape)), Alignment.Center) { if (yes) Icon(Icons.Check, size = 16.dp, color = look.onSolid) }
                        Column(Modifier.weight(1f)) { Txt(w.title, Type.title, lines = 1); Small(w.sub, lines = 2) }
                    }
                }
            }
        },
        button = {
            if (list.isEmpty()) Pill("Write the first one", Modifier.fillMaxWidth(), Icons.Plus) { shell.nav.go(Route.GoalForm(year = year)) }
            else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                SoftPill("Letter", Modifier.weight(1f), Icons.Mail.takeIf { LocalDensity.current.fontScale < 1.3f }, 58.dp) { shell.nav.go(Route.Letter(year)) }
                Pill(if (signed) "Sign it again" else "Sign $year", Modifier.weight(1.5f), enabled = fits) {
                    shell.nav.go(Route.YearSign(year, picked.filter { !it.old }.map { it.goal }, picked.filter { it.old }.map { it.goal }, list.filter { !it.old && !on(it) }.map { it.goal }))
                }
            }
        },
        onTop = { BowlLayer(bowl) },
    ) { room ->
        val r = min(min(room.width, 480f) * .30f, room.height * .42f)
        LaunchedEffect(room) { shell.glass.come(room.y, r, glow = 0f, aura = .25f, haze = .3f, x = room.x); bowl.place(room.x, room.y, r) }
        LaunchedEffect(list, picked.map { it.goal }) {
            for (w in list) if (!on(w) && bowl.has(w.goal)) bowl.takeOut(w.goal)
            if (!calm && list.isNotEmpty() && picked.none { bowl.has(it.goal) }) delay(500)
            for (w in picked) if (!bowl.has(w.goal)) { bowl.drop(w.goal, PICTURES[w.icon % PICTURES.size], .30f); if (!calm) delay(260) }
        }
        Box(
            Modifier.fillMaxSize().pointerInput(room) {
                // A finger in the glass stirs them.
                awaitEachGesture {
                    val down = awaitFirstDown()
                    bowl.finger = Offset(down.position.x / density, down.position.y / density)
                    drag(down.id) { bowl.finger = Offset(it.position.x / density, it.position.y / density); it.consume() }
                    bowl.finger = null
                }
            },
        )
    }
}

/** Which small picture and colour the balls get, in this order. */
private val PICTURES = listOf(0, 3, 4, 2, 6)

/** A year is signed the way a day is: pull up the glass. Four quarters light up, one after another. */
@Composable
fun YearSignPage(year: Int, keep: List<Long>, carry: List<Long>, leave: List<Long>) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val calm = LocalCalm.current
    val glass = shell.glass
    val scope = rememberCoroutineScope()
    val list = remember(shell.aims) { (keep + carry).mapNotNull { id -> shell.aims.filter { it.goal.id == id }.maxByOrNull { it.target.quarter } } }
    var signed by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    // The list as it was signed. Carrying a goal over changes what the page reads.
    val rows = remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    if (!signed) rows.value = list.map { it.goal.title to it.target.title }
    val t = if (done) seconds(done, 5f).value else 0f
    LaunchedEffect(Unit) { if (!signed) glass.waitBelow() }

    fun sign() {
        if (signed) return
        signed = true
        scope.launch {
            if (!shell.did { shell.store.signYear(year, carry, leave) }) { signed = false; glass.pullDone(); glass.waitBelow(); return@launch }
            shell.sound.play(Sound.SIGN)
            glass.pullDone()
            done = true
            if (!calm) delay(650)
            for (i in 0..3) { glass.shake(.03f); shell.haptics.play(Feeling.TICK); if (!calm) delay(330) }
            glass.shake(.06f)
            shell.haptics.play(Feeling.SIGN)
        }
    }

    if (!signed) {
        Page(gap = 18.dp, clear = 150.dp) {
            BackBar("$year")
            Headline("$year is for", if (rows.value.size == 1) "one thing" else "${Say.count(rows.value.size).lowercase()} things")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.value.forEachIndexed { i, (title, sub) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).surface(RoundedCornerShape(24.dp)).padding(horizontal = 18.dp, vertical = 13.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                        Txt("${i + 1}", type(24, 350, 1.1f, figures = true), Modifier.width(20.dp), look.emberInk)
                        Column(Modifier.weight(1f)) { Txt(title, Type.title, lines = 2); Small(sub, lines = 1) }
                    }
                }
            }
            Small("Signing locks nothing for good. Every quarter you decide again what goes on.", Modifier.padding(horizontal = 4.dp), size = 15)
            Spacer(Modifier.height(180.dp))
        }
        OverGlass { Dome("Swipe up to sign $year", glass, shell.haptics, onTap = { shell.say("Pull it up to sign") }) { sign() } }
        return
    }
    val started = shell.today.year >= year
    Hero(
        bar = { BackBar("", close = true, onBack = { shell.nav.start(Route.Today) }) },
        foot = {
            Column(Modifier.arrive(done, 2200), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
                Caption("Signed", "Four quarters, one light each.\n" + if (started) "Today is day ${shell.today.dayOfYear}." else "It starts on ${Say.weekday(LocalDate.of(year, 1, 1))}.", size = 40)
                Pill(if (started) "Open day ${shell.today.dayOfYear}" else "Done", Modifier.fillMaxWidth()) { shell.nav.start(Route.Today) }
            }
        },
        onTop = { room ->
            if (done) {
                val r = ringOf(room)
                Box(Modifier.fillMaxSize().drawBehind {
                    for (i in 0..3) {
                        val a = if (calm) 1f else soft(.65f + i * .33f, 1.07f + i * .33f, t)
                        lightArc(room.x, room.y, r * .835f, r * .17f, (-PI / 2 + i * PI / 2 + .13).toFloat(), (PI / 2 - .26).toFloat(), Light.of(i + 1), a)
                    }
                })
                Txt("$year", type((r * .42f).toInt().coerceIn(30, 52), 300, 1f, -.04f, figures = true).inGlass(), Modifier.middleAt(room.x, room.y).arrive(true, 500), lines = 1, align = TextAlign.Center)
            }
        },
    ) { room -> LaunchedEffect(room, done) { if (done) glass.become(room.y, ringOf(room), glow = 0f, aura = .5f, x = room.x) } }
}

private fun ringOf(room: Room): Float = min(min(room.width, 480f) * .34f, room.height * .40f)
