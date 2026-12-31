package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novapixelstudios.resolve.Graph
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.alarm.Ringing
import com.novapixelstudios.resolve.alarm.signed
import com.novapixelstudios.resolve.design.Backdrop
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LensBox
import com.novapixelstudios.resolve.design.LensDriver
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Mood
import com.novapixelstudios.resolve.design.ResolveTheme
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.Tag
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Ladder
import com.novapixelstudios.resolve.planner.Ring
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.Stage
import com.novapixelstudios.resolve.planner.State
import com.novapixelstudios.resolve.planner.Stop
import com.novapixelstudios.resolve.route
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The full alarm. The light beats in the glass until it is pulled up, and then the same glass becomes the timer.
 *
 * It also has to work after a restart, before the phone was unlocked for the first time. The database is closed then, so
 * this screen only reads the plan file.
 */
@Composable
fun AlarmScreen(graph: Graph, ring: Ring, onOpen: (Route) -> Unit, onClose: () -> Unit) = ResolveTheme(isDark(graph), lightNow(graph)) {
    val calm = LocalCalm.current
    val look = LocalLook.current
    val scope = rememberCoroutineScope()
    val alarms = graph.alarms
    val glass = remember { LensDriver(calm, onSlow = graph::plainGlass) }
    glass.accent = look.accent.light
    val settings by graph.settings.flow.live(graph.settings.now)
    val saved = remember(ring) { alarms.saved() }
    var item by remember(ring.itemId) { mutableStateOf(saved.plan.items.firstOrNull { it.id == ring.itemId }) }
    val line = saved.lines[ring.itemId]
    // A morning whose day was signed after midnight has nothing left to sign.
    val ready = remember(ring) { ring.stage == Stage.WAKE && saved.plan.signed(ring.at.toLocalDate()) }
    var started by remember(ring.itemId) { mutableStateOf(false) }
    // The glass flies over this page and shows it on its way. Then it has become the timer.
    var landed by remember(ring.itemId) { mutableStateOf(false) }
    var done by remember(ring.itemId) { mutableStateOf(false) }
    val ringing by alarms.ringing.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(graph.now.local()) }

    // A tougher stop is only for the full alarm. Before the first unlock nothing could be kept, so then it is a swipe.
    val context = LocalContext.current
    val stop = remember(ring) { if (ring.stage == Stage.FULL_ALARM && graph.unlocked) item?.stop?.orSwipe(context, settings.stopCode) ?: Stop.SWIPE else Stop.SWIPE }
    // Once it is open it stays open, also when the next round begins before the glass is pulled.
    var open by remember(ring.itemId) { mutableStateOf(false) }
    val shut = stop != Stop.SWIPE && !open

    LaunchedEffect(Unit) { glass.run() }
    LaunchedEffect(ring, shut) { if (!started) { if (shut) glass.waitBelow() else glass.alarm() } }
    LaunchedEffect(Unit) { while (true) { now = graph.now.local(); delay(1000 - graph.now.ms() % 1000) } }
    LaunchedEffect(ring.itemId) {
        val id = ring.itemId
        if (id != null && graph.unlocked) graph.store.item(id).distinctUntilChanged().follow { fresh ->
            item = fresh
            // It was answered from the notification, so there is nothing left to ring for.
            if (!started && !done && fresh?.state != State.OPEN) onClose()
        }
    }
    val view = LocalView.current
    LaunchedEffect(ringing != null, started) { if (!started) view.keepScreenOn = ringing != null }

    fun begin(id: Long) {
        started = true
        graph.haptics.play(Feeling.TICK)
        glass.timer(glass.height * .455f, 1f)
        scope.launch { alarms.start(id)?.let { item = it } }
        scope.launch { if (!calm) delay((LensDriver.LEAVE * 1000).toLong()); glass.pullDone(); landed = true }
    }
    fun finish(id: Long) {
        if (done) return
        // Before the first unlock the database is shut, so the rest happens in the app.
        if (!graph.unlocked) return onOpen(Route.Focus(id))
        done = true
        glass.finish()
        graph.sound.play(Sound.DONE)
        scope.launch { alarms.done(id); delay(1700); onClose() }
    }

    fun unlock(picture: ByteArray?) {
        open = true
        val id = ring.itemId
        if (picture != null && id != null) scope.launch { keepPhoto(context, picture)?.let { graph.store.keepPhoto(id, it) } }
    }

    CompositionLocalProvider(LocalClock provides graph.now) {
        BoxWithConstraints(Modifier.fillMaxSize().background(look.bg)) {
            glass.resize(maxWidth.value, maxHeight.value, bottomInset().value)
            LensBox(glass.lens, Modifier.fillMaxSize(), plain = settings.plainGlass == true) {
                Backdrop(if (started) Mood.FOCUS else Mood.ALARM)
                if (!landed) Box(Modifier.fillMaxSize().pullFade(glass)) {
                    val silence = { graph.haptics.play(Feeling.TICK); alarms.silence() }
                    val answer: () -> Unit = { if (!started) ring.itemId?.let { onOpen(Route.Answer(item = it)) } }
                    val room = Modifier.makeRoom(glass)
                    if (stop == Stop.SWIPE) Calling(ring, item, line, now, ringing, ready, room, silence, answer)
                    else LockedAlarm(
                        "${Say.time(now.toLocalTime())}, ${lateSaid(item, now).lowercase()}", item?.title.orEmpty(), stop, settings.stopCode, open, graph.haptics, onOpen = ::unlock,
                        end = { if (ringing != null) RoundButton(Icons.SoundOff, "Silence this round", Modifier.align(Alignment.CenterEnd), iconSize = 20.dp, onClick = silence) },
                        below = { Answers(room, answer) },
                    )
                }
                Box(Modifier.fillMaxSize().arrive(landed, long = 500)) {
                    if (landed) FocusBody(
                        item, line, onBack = null,
                        onMove = { ring.itemId?.let { onOpen(Route.Answer(item = it)) } },
                        onPause = { graph.haptics.play(Feeling.TICK); item?.let { i -> glass.pause(!i.paused); scope.launch { alarms.pause(i.id, !i.paused) } } },
                        onMore = { graph.haptics.play(Feeling.TICK); item?.let { i -> scope.launch { alarms.more(i.id) } } },
                        onNext = { graph.haptics.play(Feeling.PASS); item?.let { i -> scope.launch { alarms.nextPart(i.id) } } },
                        onDone = { item?.let { finish(it.id) } },
                    )
                }
            }
            if (started) FocusClock(item, glass, done, Modifier.arrive(landed, long = 500), graph.haptics)
            else Dome(
                if (shut) "Still locked" else when (ring.stage) { Stage.WAKE -> if (ready) "Swipe up to get up" else "Swipe up to sign"; Stage.TEST -> "Swipe up to stop"; else -> "Swipe up to start" },
                glass, graph.haptics, strong = true, enabled = !shut,
            ) {
                val id = ring.itemId
                when {
                    id != null -> begin(id)
                    ring.stage == Stage.WAKE -> {
                        graph.haptics.play(Feeling.TICK)
                        // Written down before the page goes, or the next round would still come.
                        scope.launch { alarms.awake(); onOpen(if (ready) Route.Today else Route.Sign(now.toLocalDate().route)) }
                    }
                    else -> { graph.haptics.play(Feeling.TICK); alarms.silence(); alarms.notices.clearTest(); onClose() }
                }
            }
        }
    }
}

private fun lateSaid(item: Item?, now: LocalDateTime): String = if (item == null) "Alarm" else Ladder.lateBy(item, now).let { if (it < 1) "Now" else "${Say.minutes(it.toInt())} late" }

/** A move or a drop is an answer too, however the alarm is locked. */
@Composable
private fun Answers(modifier: Modifier, onAnswer: () -> Unit) {
    SoftPill("Move", modifier, icon = Icons.ArrowRight, onClick = onAnswer)
    SoftPill("Drop", modifier, icon = Icons.Close, onClick = onAnswer)
}

@Composable
private fun Calling(ring: Ring, item: Item?, line: String?, now: LocalDateTime, ringing: Ringing?, ready: Boolean, room: Modifier, onSilence: () -> Unit, onAnswer: () -> Unit) {
    val look = LocalLook.current
    val tag = when {
        ring.stage == Stage.WAKE -> "Good morning"
        ring.stage == Stage.TEST -> "Test"
        else -> lateSaid(item, now)
    }
    val title = item?.title ?: if (ready) "Time to get up" else if (ring.stage == Stage.WAKE) "Sign the day" else "This is how it rings"
    val sub = when {
        ringing?.speaks == true -> "This is you, on why it matters"
        item != null -> line ?: Say.minutes(item.minutes)
        ready -> "The day is signed and waits for you"
        ring.stage == Stage.WAKE -> "Pick your three before the day picks for you"
        else -> "A must rings like this until you act"
    }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), Alignment.TopCenter) {
        val high = maxHeight
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Tag(tag, look.emberWash, look.emberInk, Modifier.align(Alignment.Center), height = 34.dp, size = 15)
                if (ringing != null) RoundButton(Icons.SoundOff, "Silence this round", Modifier.align(Alignment.CenterEnd), iconSize = 20.dp, onClick = onSilence)
            }
            Txt(Say.time(now.toLocalTime()), type(100, 250, 1f, -.055f, figures = true), Modifier.padding(top = high * .05f), lines = 1)
            Txt(title, type(33, 550, 1.1f, -.025f), Modifier.padding(top = 22.dp).widthIn(max = 320.dp).semantics { heading() }, align = TextAlign.Center, lines = 3)
            Small(sub, Modifier.padding(top = 12.dp).widthIn(max = 290.dp), size = 16, align = TextAlign.Center, lines = 2)
        }
        if (item != null) Row(Modifier.align(Alignment.BottomCenter).offset(y = -(222.dp + bottomInset())), Arrangement.spacedBy(10.dp)) { Answers(room, onAnswer) }
        Box(Modifier.height(1.dp))
    }
}
