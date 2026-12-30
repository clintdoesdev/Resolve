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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novapixelstudios.resolve.Graph
import com.novapixelstudios.resolve.Route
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
import com.novapixelstudios.resolve.route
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
    var started by remember(ring.itemId) { mutableStateOf(false) }
    var done by remember(ring.itemId) { mutableStateOf(false) }
    val ringing by alarms.ringing.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(graph.now.local()) }

    LaunchedEffect(Unit) { glass.run() }
    LaunchedEffect(ring) { if (!started) glass.alarm() }
    LaunchedEffect(Unit) { while (true) { now = graph.now.local(); delay(1000 - graph.now.ms() % 1000) } }
    LaunchedEffect(ring.itemId) {
        val id = ring.itemId
        if (id != null && graph.unlocked) graph.store.item(id).distinctUntilChanged().collect { fresh ->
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
        glass.pullDone()
        scope.launch { alarms.start(id)?.let { item = it } }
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

    CompositionLocalProvider(LocalClock provides graph.now) {
        BoxWithConstraints(Modifier.fillMaxSize().background(look.bg)) {
            glass.resize(maxWidth.value, maxHeight.value, bottomInset().value)
            LensBox(glass.lens, Modifier.fillMaxSize(), plain = settings.plainGlass == true) {
                Backdrop(if (started) Mood.FOCUS else Mood.ALARM)
                Box(Modifier.fillMaxSize().pullFade(glass)) {
                    if (started) FocusBody(
                        item, line, onBack = null,
                        onMove = { ring.itemId?.let { onOpen(Route.Answer(item = it)) } },
                        onPause = { graph.haptics.play(Feeling.TICK); item?.let { i -> glass.pause(!i.paused); scope.launch { alarms.pause(i.id, !i.paused) } } },
                        onMore = { graph.haptics.play(Feeling.TICK); item?.let { i -> scope.launch { alarms.more(i.id) } } },
                        onDone = { item?.let { finish(it.id) } },
                    ) else Calling(ring, item, line, now, ringing != null, onSilence = { graph.haptics.play(Feeling.TICK); alarms.silence() }, onAnswer = { ring.itemId?.let { onOpen(Route.Answer(item = it)) } })
                }
            }
            if (started) FocusClock(item, glass, done)
            else Dome(
                when (ring.stage) { Stage.WAKE -> "Swipe up to sign"; Stage.TEST -> "Swipe up to stop"; else -> "Swipe up to start" },
                glass, graph.haptics, strong = true,
            ) {
                val id = ring.itemId
                when {
                    id != null -> begin(id)
                    ring.stage == Stage.WAKE -> { alarms.silence(); onOpen(Route.Sign(now.toLocalDate().route)) }
                    else -> { graph.haptics.play(Feeling.TICK); alarms.silence(); alarms.notices.clearTest(); onClose() }
                }
            }
        }
    }
}

@Composable
private fun Calling(ring: Ring, item: Item?, line: String?, now: java.time.LocalDateTime, sounds: Boolean, onSilence: () -> Unit, onAnswer: () -> Unit) {
    val look = LocalLook.current
    val tag = when {
        ring.stage == Stage.WAKE -> "Good morning"
        ring.stage == Stage.TEST -> "Test"
        item == null -> "Alarm"
        else -> Ladder.lateBy(item, now).let { if (it < 1) "Now" else "${Say.minutes(it.toInt())} late" }
    }
    val title = item?.title ?: if (ring.stage == Stage.WAKE) "Sign the day" else "This is how it rings"
    val sub = when {
        item != null -> line ?: Say.minutes(item.minutes)
        ring.stage == Stage.WAKE -> "Pick your three before the day picks for you"
        else -> "A must rings like this until you act"
    }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), Alignment.TopCenter) {
        val high = maxHeight
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Tag(tag, look.emberWash, look.emberInk, Modifier.align(Alignment.Center), height = 34.dp, size = 15)
                if (sounds) RoundButton(Icons.SoundOff, "Silence this round", Modifier.align(Alignment.CenterEnd), iconSize = 20.dp, onClick = onSilence)
            }
            Txt(Say.time(now.toLocalTime()), type(100, 250, 1f, -.055f, figures = true), Modifier.padding(top = high * .05f), lines = 1)
            Txt(title, type(33, 550, 1.1f, -.025f), Modifier.padding(top = 22.dp).widthIn(max = 320.dp).semantics { heading() }, align = TextAlign.Center, lines = 3)
            Small(sub, Modifier.padding(top = 12.dp).widthIn(max = 290.dp), size = 16, align = TextAlign.Center, lines = 2)
        }
        if (item != null) Row(Modifier.align(Alignment.BottomCenter).offset(y = -(222.dp + bottomInset())), Arrangement.spacedBy(10.dp)) {
            SoftPill("Move", icon = Icons.ArrowRight, onClick = onAnswer)
            SoftPill("Drop", icon = Icons.Close, onClick = onAnswer)
        }
        Box(Modifier.height(1.dp))
    }
}
