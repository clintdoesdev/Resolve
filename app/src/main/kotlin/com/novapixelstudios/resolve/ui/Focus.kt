package com.novapixelstudios.resolve.ui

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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LensDriver
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.TopBar
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.guide.FirstTime
import com.novapixelstudios.resolve.guide.Guide
import com.novapixelstudios.resolve.guide.spot
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.ProofKind
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.State
import kotlinx.coroutines.delay

/** Where the middle of the timer sits, in parts of the screen. */
private const val MIDDLE = .455f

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
        shell.store.item(id).collect { now ->
            if (now == null || now.state != State.RUNNING || shell.finishing) return@collect
            val left = part(now, shell.graph.now.ms())
            if (!begun) { begun = true; shell.glass.timer(shell.glass.height * MIDDLE, left, start) } else if (shell.graph.now.ms() - first > 700) shell.glass.timeLeft(left)
            if (now.paused) shell.glass.pause(true) else if (begun) shell.glass.pause(false)
        }
    }
    FocusBody(
        item = it, line = it?.let(shell::goalLine), sound = shell.settings.sound,
        onBack = { shell.sound.play(Sound.TAP); shell.nav.back() },
        onSound = { shell.graph.settings.update { s -> s.copy(sound = !s.sound) }; shell.sound.tick() },
        onPause = { shell.sound.tick(); shell.act { if (it?.paused == true) shell.store.start(id) else shell.store.pause(id) } },
        onMore = { shell.sound.tick(); shell.act { shell.store.extend(id) } },
        onDone = { it?.let(shell::finishFocus) },
    )
    FirstTime("focus", Guide.Timing, ready = it?.state == State.RUNNING)
}

internal fun part(item: Item, ms: Long): Float = if (item.plannedMs <= 0) 0f else (item.leftMs(ms).toFloat() / item.plannedMs).coerceIn(0f, 1f)

@Composable
fun FocusBody(item: Item?, line: String?, sound: Boolean, onBack: (() -> Unit)?, onSound: () -> Unit, onPause: () -> Unit, onMore: () -> Unit, onDone: () -> Unit) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), Alignment.TopCenter) {
        if (item == null) return@Box
        val start = item.startedAt
        TopBar(
            item.title, Modifier.widthIn(max = 560.dp).padding(horizontal = 20.dp, vertical = 14.dp),
            sub = if (start != null && item.state == State.RUNNING) spanOf(item, LocalClock.current) else null,
            start = { if (onBack != null) RoundButton(Icons.ChevronDown, "Back to today", iconSize = 22.dp, onClick = onBack) },
            end = { RoundButton(if (sound) Icons.SoundOn else Icons.SoundOff, "Touch sounds", iconSize = 20.dp, onClick = onSound) },
        )
        Column(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp + bottomInset()),
            Arrangement.spacedBy(22.dp), Alignment.CenterHorizontally,
        ) {
            if (line != null) Small(line, size = 15, align = TextAlign.Center)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                RoundButton(if (item.paused) Icons.Play else Icons.Pause, if (item.paused) "Go on" else "Pause", size = 66.dp, iconSize = 24.dp, onClick = onPause)
                Pill("Done", Modifier.weight(1f), Icons.Check, height = 66.dp, style = type(18, 560, 1.2f), onClick = onDone)
                Box(Modifier.press("Add 15 minutes", onClick = onMore).size(66.dp).surface(CircleShape), Alignment.Center) { Txt("+15", type(17, 530, figures = true)) }
            }
        }
    }
}

/** "16:00 to 17:00": from when it was started to when the time is up. */
private fun spanOf(item: Item, now: com.novapixelstudios.resolve.data.Now): String {
    val from = Say.time(now.localAt(item.startedAt!!).toLocalTime())
    val to = item.endsAt?.let { Say.time(now.localAt(it).toLocalTime()) } ?: return "Started at $from"
    return "$from to $to"
}

val LocalClock = androidx.compose.runtime.staticCompositionLocalOf { com.novapixelstudios.resolve.data.Now() }

@Composable
fun FocusOnTop(id: Long) {
    val shell = LocalShell.current
    val item by remember(id) { shell.store.item(id) }.live(null)
    FocusClock(item, shell.glass, shell.finishing, Modifier.spot("clock"))
}

/** The clock over the lens. It counts by itself and keeps the ring in step. */
@Composable
fun FocusClock(item: Item?, glass: LensDriver, done: Boolean, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val now = LocalClock.current
    var ms by remember { mutableLongStateOf(now.ms()) }
    LaunchedEffect(item, done) {
        while (item != null && !done) {
            ms = now.ms()
            if (!item.paused) glass.timeLeft(part(item, ms))
            delay(1000 - (item.leftMs(ms).let { if (item.paused) 0 else 1000 - it % 1000 }) % 1000)
        }
    }
    if (item == null) return
    val left = (item.leftMs(ms) + 999) / 1000
    val said = Say.minutes(((left + 59) / 60).toInt())
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        val r = glass.timerRadius
        Box(
            Modifier.offset(y = (glass.height * MIDDLE - r).dp).size((r * 2).dp).then(modifier).clearAndSetSemantics { contentDescription = if (done) "Done" else if (item.paused) "Paused, $said left" else "$said left" },
            Alignment.Center,
        ) {
            AnimatedContent(done, transitionSpec = { fadeIn(androidx.compose.animation.core.tween(500, 160)) togetherWith fadeOut(androidx.compose.animation.core.tween(160)) }, label = "clock") { over ->
                if (over) Txt("Done", type(46, 450, 1f, -.03f)) else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val text = if (left >= 3600) "%d:%02d:%02d".format(left / 3600, left / 60 % 60, left % 60) else "%02d:%02d".format(left / 60, left % 60)
                    Txt(text, type(if (left >= 3600) 48 else 62, 300, 1f, -.045f, figures = true), color = if (item.paused) look.ink2 else look.ink)
                    if (left == 0L) Small("Time is up", size = 15) else if (item.paused) Small("Paused", size = 15)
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
            sound.play(if (item.must) Sound.DONE_MUST else Sound.DONE)
            store.done(item.id)
            delay(1500)
            if (item.must || (stepOf(item)?.proof ?: ProofKind.NONE) != ProofKind.NONE) nav.swap(Route.ProofOf(item.id)) else {
                nav.start(Route.Today)
                resolvedIfOver(item.day)
            }
        } catch (e: com.novapixelstudios.resolve.planner.RuleBroken) {
            nav.start(Route.Today)
        } finally {
            delay(300)
            finishing = false
        }
    }
}
