package com.novapixelstudios.resolve.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Field
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Label
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.Say
import kotlinx.coroutines.delay

/** How far the welcome has come: the glass waits, the name is read through it, and then the glass has landed. */
enum class Hello { WAITS, READS, LANDED }

/** A dome of glass that is pulled up into a lens. The name can only be read through it, until it lands. */
@Composable
fun WelcomePage() {
    val shell = LocalShell.current
    val glass = shell.glass
    val calm = LocalCalm.current
    val hello = shell.hello
    LaunchedEffect(Unit) { if (hello == Hello.WAITS) glass.waitBelow() else shell.meet(again = true) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val high = maxHeight
        if (hello == Hello.WAITS) {
            Headline("Bring your day", "into focus", Modifier.fillMaxWidth().offset(y = high * .39f).padding(horizontal = 24.dp), size = 40, align = TextAlign.Center)
            return@BoxWithConstraints
        }
        val density = LocalDensity.current.density
        val shown by animateFloatAsState(if (hello == Hello.LANDED) 1f else 0f, tween(if (calm) 1 else 700, delayMillis = if (calm) 0 else 200), label = "line")
        // Until the glass has landed, the name exists only inside it.
        Box(
            Modifier.fillMaxSize().drawWithContent {
                if (hello == Hello.READS) {
                    glass.lens.watch()
                    val at = Offset(glass.lens.x * density, glass.lens.y * density)
                    clipPath(Path().apply { addOval(Rect(at, glass.lens.r * density)) }) { this@drawWithContent.drawContent() }
                } else drawContent()
            },
            Alignment.TopCenter,
        ) {
            Txt(
                "Meet RESOLVE", type(34, 560, 1.1f, -.025f),
                Modifier.offset(y = high * .5f).onGloballyPositioned { shell.nameAt = it.boundsInRoot().center.y / density }.semantics { heading() },
            )
        }
        Txt(
            "Plan the year.\nFinish the day.", type(30, 350, 1.24f, -.025f), Modifier.fillMaxWidth().offset(y = high * .5f + 42.dp).graphicsLayer { alpha = shown; translationY = (1 - shown) * 8.dp.toPx() }, align = TextAlign.Center,
        )
        Column(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp + bottomInset()).graphicsLayer { alpha = shown; translationY = (1 - shown) * 18.dp.toPx() },
            Arrangement.spacedBy(10.dp),
        ) {
            val ready = hello == Hello.LANDED
            Pill("Set up my day", Modifier.fillMaxWidth(), enabled = ready) { shell.sound.play(Sound.TAP); shell.nav.go(Route.SetUp) }
            SoftPill("Look around", Modifier.fillMaxWidth(), height = 54.dp, enabled = ready) {
                shell.sound.play(Sound.TAP)
                shell.set { it.copy(welcomed = true) }
                shell.nav.start(Route.Today)
                shell.guide.tour()
            }
        }
    }
}

@Composable
fun WelcomeOnTop() {
    val shell = LocalShell.current
    if (shell.hello != Hello.WAITS) return
    Dome("Swipe up to start", shell.glass, shell.sound, shell.haptics, onTap = { shell.say("Pull it up") }) { shell.sound.play(Sound.LIFT); shell.meet() }
}

/** The lens glides over the name, lands above it, and everything a day can hold floats out. */
fun Shell.meet(again: Boolean = false) = later {
    if (!again) hello = Hello.READS
    glass.pullDone()
    var frames = 0
    while (nameAt == 0f && frames++ < 60) withFrameNanos { }
    val y = nameAt
    if (!again) {
        glass.read(y)
        delay(1350)
        sound.play(Sound.SETTLE)
        glass.settle(glass.width / 2, y - 80, 42f)
        delay(230)
        hello = Hello.LANDED
        delay(620)
    } else {
        hello = Hello.LANDED
        glass.read(y - 80, 42f)
        delay(300)
    }
    repeat((glass.width / 18).toInt().coerceIn(16, 22)) { i ->
        if (nav.top != Route.Welcome) return@later
        glass.marbles.letOut(glass, i)
        delay(85)
    }
}

/** A name, the hours of a day, and how much of them is free. Everything else has a good default. */
@Composable
fun SetUpPage() {
    val shell = LocalShell.current
    val s by shell.graph.settings.flow.live(shell.settings)
    var name by remember { mutableStateOf(shell.settings.name) }
    var sheet by remember { mutableStateOf<String?>(null) }
    Page(gap = 18.dp, foot = {
        Pill("Next", Modifier.fillMaxWidth(), Icons.ArrowRight) {
            shell.sound.play(Sound.TAP)
            shell.set { it.copy(name = name.trim(), welcomed = true) }
            shell.nav.swap(Route.AlarmCheck(first = true))
        }
    }) {
        BackBar("")
        Headline("When does", "your day happen?")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Your name")
            BoxedLine(name, "It stays on this phone", label = "Your name", filter = { it.take(40) }) { name = it }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Your hours")
            Field(Icons.Sunrise, "Wake up", Modifier.fillMaxWidth(), Say.time(s.hours.wake), arrow = true) { shell.sound.play(Sound.TAP); sheet = "wake" }
            Field(Icons.Sunset, "Close the day", Modifier.fillMaxWidth(), Say.time(s.hours.close), arrow = true) { shell.sound.play(Sound.TAP); sheet = "close" }
            Field(Icons.Moon, "Go quiet", Modifier.fillMaxWidth(), Say.time(s.hours.sleep), arrow = true) { shell.sound.play(Sound.TAP); sheet = "sleep" }
        }
        FreeHours(s.freeMinutes) { m -> shell.haptics.play(com.novapixelstudios.resolve.design.Feeling.TICK); shell.graph.settings.update { it.copy(freeMinutes = m) } }
    }
    val close = { sheet = null }
    when (sheet) {
        "wake" -> TimeSheet("When do you wake up?", s.hours.wake, close) { t -> close(); shell.set { it.copy(hours = it.hours.copy(wake = t)) } }
        "close" -> TimeSheet("When do you close the day?", s.hours.close, close) { t -> close(); shell.set { it.copy(hours = it.hours.copy(close = t)) } }
        "sleep" -> TimeSheet("When does it go quiet?", s.hours.sleep, close) { t -> close(); shell.set { it.copy(hours = it.hours.copy(sleep = t)) } }
    }
}
