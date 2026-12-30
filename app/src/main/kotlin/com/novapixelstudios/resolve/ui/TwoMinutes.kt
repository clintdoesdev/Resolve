package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.data.Store
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Reason
import com.novapixelstudios.resolve.planner.Rules
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.State
import kotlin.math.min
import kotlinx.coroutines.delay

private const val TWO = 2 * Item.MINUTE

/** What was moved more than once is too big to begin. Two minutes of it are not. */
fun Shell.offersTwo(item: Item): Boolean = item.moves >= 2 && item.state == State.OPEN && item.day == today && item.minutes > 2

/**
 * Two minutes of something that keeps being moved. It is a real start, on the clock and in the record. After two minutes
 * there are two honest ways on: enough for now, or keep going.
 */
@Composable
fun TwoPage(id: Long) {
    val shell = LocalShell.current
    val now = shell.graph.now
    val found by remember(id) { shell.store.item(id) }.live(null)
    val item = found ?: return
    val running = item.state == State.RUNNING
    var worked by remember { mutableLongStateOf(item.workedMs(now.ms())) }
    val over = running && worked >= TWO
    var watched by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }

    // Answered from the notification, or somewhere else.
    LaunchedEffect(item.state) { if (item.state.answered && !leaving) shell.nav.start(Route.Today) }
    LaunchedEffect(item) {
        while (item.state == State.RUNNING) {
            worked = item.workedMs(now.ms())
            if (worked < TWO) watched = true else break
            if (item.paused) break
            delay(1000 - worked % 1000 + 5)
        }
    }
    LaunchedEffect(over) {
        // Someone who comes back later does not need to hear it any more.
        if (!over || !watched) return@LaunchedEffect
        shell.sound.play(Sound.TIME_UP)
        shell.glass.light(Light.LIME)
        shell.glass.ease(com.novapixelstudios.resolve.design.Part.ARC, 1f, 5f)
        shell.glass.shake(.05f)
    }
    val view = LocalView.current
    DisposableEffect(running) { view.keepScreenOn = running; onDispose { view.keepScreenOn = false } }

    fun enough() = shell.later {
        val to = nextDays(shell.today, shell).first()
        leaving = true
        if (!shell.did { shell.store.move(id, to, Reason.TOO_BIG, if (Rules.mustShrink(item)) Store.halved(item.minutes) else null) }) { leaving = false; return@later }
        shell.tick()
        shell.nav.start(Route.Today)
        shell.say("You began. It is back ${Say.near(to, shell.today)}" + (item.start?.let { " at ${Say.time(it)}" } ?: ""), "Undo") { shell.undo(item) }
        shell.resolvedIfOver(item.day)
    }

    Hero(
        bar = { BackBar(item.title) },
        foot = {
            when {
                over -> Caption("Two minutes done", "You are in it now. It is up to you.")
                running -> Caption("Just begin", "Only the first small thing. Then you may stop.")
                else -> Caption("Moved ${times(item.moves)}", "Do two minutes of it. Then you may stop.")
            }
        },
        button = {
            when {
                over -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    SoftPill("Enough for now", Modifier.weight(1f), height = 58.dp) { enough() }
                    Pill("Keep going", Modifier.weight(1f)) { shell.tick(); shell.nav.swap(Route.Focus(id)) }
                }
                running -> SoftPill("Done already", Modifier.fillMaxWidth(), Icons.Check, height = 58.dp) { leaving = true; shell.nav.start(Route.Today); shell.finish(item) }
                else -> Pill("Start two minutes", Modifier.fillMaxWidth(), Icons.Play) { shell.haptics.play(Feeling.PASS); shell.act { shell.store.start(id) } }
            }
        },
        onTop = { room ->
            val left = if (running) ((TWO - worked).coerceAtLeast(0) + 999) / 1000 else TWO / 1000
            val said = if (over) "Two minutes done" else "${left / 60} minutes and ${left % 60} seconds left"
            GlassNumber(if (over) "2:00" else "%d:%02d".format(left / 60, left % 60), Modifier.middleAt(room.x, room.y).clearAndSetSemantics { contentDescription = said }, size = (glassOf(room) * .5f).toInt().coerceIn(28, 62))
        },
    ) { room ->
        LaunchedEffect(room, running) {
            val left = if (running) (1 - worked / TWO.toFloat()).coerceIn(0f, 1f) else 1f
            shell.glass.come(room.y, glassOf(room), if (over) Light.LIME else shell.glass.accent, if (over) 1f else left, glow = if (running) 1f else .6f, x = room.x, sweep = !running)
        }
        LaunchedEffect(worked) { if (running && !over) shell.glass.timeLeft(1 - worked / TWO.toFloat()) }
    }
}

private fun glassOf(room: Room): Float = min(min(room.width, 480f) * .30f, room.height * .38f)

/** "twice", "three times". */
fun times(n: Int): String = when (n) { 1 -> "once"; 2 -> "twice"; else -> "${Say.count(n).lowercase()} times" }
