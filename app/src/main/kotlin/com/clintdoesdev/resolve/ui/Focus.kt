package com.clintdoesdev.resolve.ui

import android.os.BatteryManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.clintdoesdev.resolve.Route
import com.clintdoesdev.resolve.design.Feeling
import com.clintdoesdev.resolve.design.Haptics
import com.clintdoesdev.resolve.design.Icons
import com.clintdoesdev.resolve.design.LensDriver
import com.clintdoesdev.resolve.design.LocalLook
import com.clintdoesdev.resolve.design.Pill
import com.clintdoesdev.resolve.design.RoundButton
import com.clintdoesdev.resolve.design.SoftPill
import com.clintdoesdev.resolve.design.Small
import com.clintdoesdev.resolve.design.Sound
import com.clintdoesdev.resolve.design.TopBar
import com.clintdoesdev.resolve.design.Txt
import com.clintdoesdev.resolve.design.press
import com.clintdoesdev.resolve.design.surface
import com.clintdoesdev.resolve.design.type
import com.clintdoesdev.resolve.guide.FirstTime
import com.clintdoesdev.resolve.guide.Guide
import com.clintdoesdev.resolve.guide.spot
import com.clintdoesdev.resolve.planner.Item
import com.clintdoesdev.resolve.planner.ProofKind
import com.clintdoesdev.resolve.planner.Say
import com.clintdoesdev.resolve.planner.Spot
import com.clintdoesdev.resolve.planner.State
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay

/** Where the middle of the timer sits, in parts of the screen. */
private const val MIDDLE = .455f
private const val HOUR = 60 * Item.MINUTE

/** The time left, inside the glass. */
@Composable
fun FocusPage(id: Long) {
    val shell = LocalShell.current
    val item by remember(id) { shell.store.item(id) }.live(null)
    val it = item
    // Answered somewhere else, for example from the notification.
    LaunchedEffect(it?.state) { if (it != null && it.state != State.RUNNING && !shell.finishing) shell.nav.start(Route.Today) }
    LaunchedEffect(id) {
        val first = shell.graph.now.ms()
        val start = shell.from
        shell.from = null
        var begun = false
        shell.store.item(id).follow { now ->
            if (now == null || now.state != State.RUNNING || shell.finishing) return@follow
            val left = part(now, shell.graph.now.ms())
            if (!begun) { begun = true; shell.glass.timer(shell.glass.height * MIDDLE, left, start) } else if (shell.graph.now.ms() - first > 700) shell.glass.timeLeft(left)
            if (now.paused) shell.glass.pause(true) else if (begun) shell.glass.pause(false)
        }
    }
    FocusBody(
        item = it, line = it?.let(shell::goalLine),
        onBack = { shell.nav.back() },
        onMove = { shell.nav.go(Route.Answer(item = id)) },
        onPause = { shell.tick(); shell.act { if (it?.paused == true) shell.store.start(id) else shell.store.pause(id) } },
        onMore = { shell.tick(); shell.act { shell.store.extend(id) } },
        onNext = { shell.haptics.play(Feeling.PASS); shell.act { shell.store.nextPart(id) } },
        onWait = if (it?.state == State.RUNNING && it.start != null && it.ahead(shell.now)) {
            { shell.tick(); shell.act { shell.store.wait(id); shell.say("${it.title} waits for ${Say.time(it.start!!)}") } }
        } else null,
        onDone = { it?.let(shell::finishFocus) },
    )
    if (it?.parts.orEmpty().isEmpty()) FirstTime("focus", Guide.Timing, ready = it?.state == State.RUNNING) else FirstTime("parts", Guide.Parts, ready = it?.state == State.RUNNING)
}

/** How much of the time is left. In a routine that is the time of the part that is on. */
internal fun part(item: Item, ms: Long): Float = when {
    item.parts.isNotEmpty() -> item.spot(ms)?.let { 1 - it.passed } ?: 0f
    // Nothing to count down from. The ring fills once an hour, like the hand of a clock.
    item.endless -> (item.workedMs(ms) % HOUR / HOUR.toFloat()).coerceAtLeast(.012f)
    else -> (item.leftMs(ms).toFloat() / item.plannedMs).coerceIn(0f, 1f)
}

@Composable
fun FocusBody(item: Item?, line: String?, onBack: (() -> Unit)?, onMove: () -> Unit, onPause: () -> Unit, onMore: () -> Unit, onNext: () -> Unit, onWait: (() -> Unit)? = null, onDone: () -> Unit) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        // On a charger it is a clock on the desk. Otherwise the screen may sleep: the timer goes on on the lock screen.
        view.keepScreenOn = view.context.getSystemService(BatteryManager::class.java).isCharging
        onDispose { view.keepScreenOn = false }
    }
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), Alignment.TopCenter) {
        if (item == null) return@Box
        val start = item.startedAt
        TopBar(
            item.title, Modifier.widthIn(max = 560.dp).padding(horizontal = 20.dp, vertical = 14.dp),
            sub = if (start != null && item.state == State.RUNNING) spanOf(item, LocalClock.current) else null,
            start = { if (onBack != null) RoundButton(Icons.ChevronDown, "Back to today", iconSize = 22.dp, onClick = onBack) },
            end = { RoundButton(Icons.ArrowRight, "Move or drop", iconSize = 21.dp, onClick = onMove) },
        )
        Column(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp + bottomInset()),
            Arrangement.spacedBy(22.dp), Alignment.CenterHorizontally,
        ) {
            val spot = if (item.parts.isEmpty()) null else rememberSpot(item)
            val next = spot?.let { item.parts.getOrNull(it.index + 1) }
            // On its side there is no room for it, and the glass says the most important thing already.
            if (LocalWindowInfo.current.containerDpSize.height < 480.dp) Unit else if (item.parts.isNotEmpty()) Small(
                if (spot == null) "That was all of it" else "${spot.index + 1} of ${item.parts.size}" + if (next == null) ", the last one" else "", size = 15, align = TextAlign.Center,
            ) else if (line != null) Small(line, size = 15, align = TextAlign.Center)
            // It was started long before its time, by accident perhaps.
            if (onWait != null) SoftPill("Wait for ${Say.time(item.start!!)}", icon = Icons.Clock, onClick = onWait)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                RoundButton(if (item.paused) Icons.Play else Icons.Pause, if (item.paused) "Go on" else "Pause", size = 66.dp, iconSize = 24.dp, onClick = onPause)
                if (next != null) Pill("Next: ${next.title.replaceFirstChar { it.lowercase() }}", Modifier.weight(1f), Icons.Skip, height = 66.dp, style = type(17, 560, 1.2f), onClick = onNext)
                else Pill("Done", Modifier.weight(1f), Icons.Check, height = 66.dp, style = type(18, 560, 1.2f), onClick = onDone)
                if (item.parts.isEmpty() && !item.endless) Box(Modifier.press("Add 15 minutes", onClick = onMore).size(66.dp).surface(CircleShape), Alignment.Center) { Txt("+15", type(17, 530, figures = true)) }
            }
        }
    }
}

/** The part of a routine that is on. It is looked up again when the time of this one is over. */
@Composable
private fun rememberSpot(item: Item): Spot? {
    val now = LocalClock.current
    var spot by remember(item) { mutableStateOf(item.spot(now.ms())) }
    LaunchedEffect(item) {
        while (item.state == State.RUNNING && !item.paused) {
            val on = item.spot(now.ms()).also { spot = it } ?: break
            delay(on.leftMs + 30)
        }
    }
    return spot
}

/** "16:00 to 17:00": from when it was started to when the time is up. */
private fun spanOf(item: Item, now: com.clintdoesdev.resolve.data.Now): String {
    val from = Say.time(now.localAt(item.startedAt!!).toLocalTime())
    val to = item.endsAt?.let { Say.time(now.localAt(it).toLocalTime()) } ?: return if (item.endless) "Since $from" else "Started at $from"
    return "$from to $to"
}

val LocalClock = androidx.compose.runtime.staticCompositionLocalOf { com.clintdoesdev.resolve.data.Now() }

@Composable
fun FocusOnTop(id: Long) {
    val shell = LocalShell.current
    val item by remember(id) { shell.store.item(id) }.live(null)
    FocusClock(item, shell.glass, shell.finishing, Modifier.spot("clock"), shell.haptics)
}

/** The clock over the lens. It counts by itself and keeps the ring in step. */
@Composable
fun FocusClock(item: Item?, glass: LensDriver, done: Boolean, modifier: Modifier = Modifier, haptics: Haptics? = null) {
    val look = LocalLook.current
    val now = LocalClock.current
    var ms by remember { mutableLongStateOf(now.ms()) }
    LaunchedEffect(item, done) {
        while (item != null && !done) {
            ms = now.ms()
            if (!item.paused) glass.timeLeft(part(item, ms))
            delay(if (item.endless) 1000 - (if (item.paused) 0 else item.workedMs(ms) % 1000) else 1000 - (item.leftMs(ms).let { if (item.paused) 0 else 1000 - it % 1000 }) % 1000)
        }
    }
    if (item == null) return
    val spot = item.spot(ms)
    val left = if (item.endless) item.workedMs(ms) / 1000 else ((spot?.leftMs ?: item.leftMs(ms)) + 999) / 1000
    // The next part begins with a push, so nobody has to look at the clock for it.
    var before by remember(item.id) { mutableStateOf(spot?.index) }
    LaunchedEffect(spot?.index) {
        if (spot != null && before != null && before != spot.index) { glass.shake(.045f); haptics?.play(Feeling.LAND) }
        before = spot?.index
    }
    val said = if (item.endless) timerSaid(item, ms) else Say.minutes(((left + 59) / 60).toInt()) + " left"
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        val r = glass.timerRadius
        if (item.parts.isNotEmpty() && !done) Box(Modifier.offset(y = (glass.height * MIDDLE - r - 26).dp).clearAndSetSemantics { }) { PartsRing(item, ms, r) }
        Box(
            Modifier.offset(y = (glass.height * MIDDLE - r).dp).size((r * 2).dp).then(modifier).clearAndSetSemantics { contentDescription = if (done) "Done" else (spot?.let { "${item.parts[it.index].title}, " } ?: "") + if (item.paused && !item.endless) "Paused, $said" else said },
            Alignment.Center,
        ) {
            AnimatedContent(done, transitionSpec = { fadeIn(androidx.compose.animation.core.tween(500, 160)) togetherWith fadeOut(androidx.compose.animation.core.tween(160)) }, label = "clock") { over ->
                if (over) Txt("Done", type(46, 450, 1f, -.03f)) else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val text = if (left >= 3600) "%d:%02d:%02d".format(left / 3600, left / 60 % 60, left % 60) else "%02d:%02d".format(left / 60, left % 60)
                    // The glass gets smaller on a phone that lies on its side, and the words go with it.
                    val size = min(r / 140, 1f)
                    Txt(text, type(((if (left >= 3600) 48 else 62) * size).toInt(), 300, 1f, -.045f, figures = true).inGlass(), color = if (item.paused) look.ink2 else look.ink, lines = 1)
                    val under = if (left == 0L && !item.endless) "Time is up" else if (item.paused) "Paused" else spot?.let { item.parts[it.index].title }
                    if (under != null) Txt(under, type(max(11, (15 * size).toInt()), 450, 1.25f).inGlass(), Modifier.padding(top = 4.dp).widthIn(max = (r * 1.25f).dp), look.ink2, align = TextAlign.Center, lines = if (size < .8f) 1 else 2)
                }
            }
        }
    }
}

/** Done, from inside the timer: the ring closes and turns lime before the page changes. */
fun Shell.finishFocus(item: Item) {
    if (finishing) return
    finishing = true
    later {
        try {
            glass.finish()
            sound.play(Sound.DONE)
            if (!did { store.done(item.id) }) return@later nav.start(Route.Today)
            delay(1500)
            if (item.must || (stepOf(item)?.proof ?: ProofKind.NONE) != ProofKind.NONE) nav.swap(Route.ProofOf(item.id)) else afterAnswers(item.day)
        } finally {
            delay(300)
            finishing = false
        }
    }
}
