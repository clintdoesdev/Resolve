package com.novapixelstudios.resolve.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Part
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.route
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The key under which the app remembers that the first light of a year was seen. */
fun lightKey(year: Int) = "light-$year"

/** "four hours left", "12 minutes left". */
internal fun hoursLeft(seconds: Long): String {
    val h = (seconds / 3600).toInt()
    val m = (seconds / 60).toInt()
    return when {
        h >= 2 -> "${Say.count(h).lowercase()} hours left"
        h == 1 -> "one hour left"
        m >= 2 -> "$m minutes left"
        else -> "a minute left"
    }
}

private fun clock(seconds: Long) = "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)

/** The last day of a year: how much of it is left, and what is worth doing in it. */
@Composable
fun EvePage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    // The page keeps the day it was opened on, also in the moment after midnight.
    val today = remember { shell.today }
    val midnight = remember { today.plusDays(1).atStartOfDay() }
    var left by remember { mutableLongStateOf(Duration.between(shell.graph.now.local(), midnight).seconds.coerceAtLeast(0)) }
    LaunchedEffect(Unit) {
        while (true) {
            left = Duration.between(shell.graph.now.local(), midnight).seconds.coerceAtLeast(0)
            if (left == 0L) { shell.nav.swap(Route.FirstLight); return@LaunchedEffect }
            delay(1000 - shell.graph.now.ms() % 1000)
        }
    }
    val day by remember { shell.store.day(today) }.live(null)
    val items by remember { shell.store.items(today) }.live(emptyList())
    val next by remember { shell.store.year(today.year + 1) }.live(null)
    val letter by remember { shell.store.year(today.year) }.live(null)
    val pages = rememberYearBook(today.year)?.let { yearPages(it).size } ?: 0
    val embers = remember { Embers() }
    val t = seconds()

    Hero(
        bar = {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column { Small(Say.longDate(today)); Txt(Say.time(shell.now.toLocalTime()), Type.title) }
                RoundButton(Icons.Close, "Close", iconSize = 21.dp) { shell.nav.back() }
            }
        },
        least = 150.dp, gap = 16.dp,
        foot = {
            Headline("${today.year} has", hoursLeft(left), Modifier.fillMaxWidth())
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val open = items.count { !it.state.answered }
                val d = day
                when {
                    d == null -> Unit
                    d.signed && open == 0 -> GoRow(Icons.Sunset, "Today is closed", "Nothing left open", done = true) { shell.nav.go(Route.Resolved(today.route)) }
                    d.signed -> GoRow(Icons.Sunset, "Close today", "${Say.things(open)} left to answer") { shell.nav.go(Route.Answer(day = today.route)) }
                    else -> GoRow(Icons.Pencil, "Sign today", if (open == 0) "It is the last page of the year" else "${Say.things(open)} on it so far") { shell.nav.go(Route.Sign(today.route)) }
                }
                if (letter?.opensToday(today) == true) GoRow(Icons.Mail, "Your letter is open", "You wrote it for today") { shell.nav.go(Route.Letter(today.year)) }
                if (pages > 0) GoRow(Icons.Book, "Look back at ${today.year}", "${Say.things(pages, "page")}, ${if (pages > 3) "two minutes" else "one minute"}") { shell.nav.go(Route.YearBook(today.year)) }
                val signed = next?.signed == true
                GoRow(Icons.Target, if (signed) "${today.year + 1} is signed" else "Choose what ${today.year + 1} is for", if (signed) "It starts at midnight" else "Three goals at most", done = signed) { shell.nav.go(Route.YearGoals(today.year + 1)) }
            }
        },
        button = { Pill("Go to midnight", Modifier.fillMaxWidth()) { shell.nav.go(Route.FirstLight) } },
        onTop = { room ->
            val r = glassOf(room)
            Txt(clock(left), type((r * .36f).toInt().coerceIn(20, 35), 350, 1.1f, -.03f, figures = true).inGlass(), Modifier.middleAt(room.x, room.y), lines = 1)
        },
    ) { room ->
        LaunchedEffect(room) { shell.glass.come(room.y, glassOf(room), arc = 1 - left / 86_400f, x = room.x, sweep = true) }
        LaunchedEffect(left / 20) { shell.glass.ease(Part.ARC, 1 - left / 86_400f) }
        Box(Modifier.fillMaxSize().drawBehind { embers.draw(this, t.value, look.accent.light.color) })
    }
}

private fun glassOf(room: Room): Float = min(min(room.width, 480f) * .25f, room.height * .42f)

// ---- midnight

private val Night = listOf(Color(7, 6, 12), Color(11, 9, 17), Color(22, 14, 20))
private val Break = listOf(Color(40, 26, 66), Color(150, 62, 74), Color(255, 148, 74))
private val Morning = listOf(Color(70, 52, 104), Color(214, 104, 84), Color(255, 196, 120))

/** The sky while the sun is at [sun], from 0 for night to 1. */
private fun sky(sun: Float, i: Int): Color = if (sun < .5f) lerp(Night[i], Break[i], sun * 2) else lerp(Break[i], Morning[i], sun * 2 - 1)

private class Star(val x: Float, val y: Float, val r: Float, val phase: Float)

private fun DrawScope.dawn(sun: Float, t: Float, stars: List<Star>, sunAt: Float, sunR: Float) {
    drawRect(Brush.verticalGradient(0f to sky(sun, 0), .58f to sky(sun, 1), 1f to sky(sun, 2)))
    for (s in stars) {
        val a = (1 - sun * 2.1f) * (.55f + .45f * sin(t * 1.3f + s.phase))
        if (a > .02f) drawCircle(Color.White.copy(alpha = a), s.r * density, Offset(s.x * size.width, s.y * size.height))
    }
    // It starts well below the edge, so the glass has only its glow to bend.
    val y = between(size.height * 1.13f, sunAt * density, sun)
    val r = between(40f, sunR, sun) * density
    val c = Offset(size.width / 2, y)
    val warm = soft(0f, .2f, sun)
    drawRect(Brush.radialGradient(0f to Color(1f, .84f, .59f, .75f * warm), .22f to Color(1f, .57f, .27f, .42f * warm), 1f to Color(1f, .43f, .2f, 0f), center = c, radius = r * 7.5f))
    if (sun > .01f) drawCircle(Brush.radialGradient(0f to Color(0xFFFFFDF4), .72f to Color(0xFFFFE9B8), 1f to Color(0x00FFBE6E), center = c, radius = r), r, c)
}

/**
 * The first moment of a year. Before midnight it waits. After it, the sun is pulled over the edge of the glass.
 *
 * The app opens here by itself the first time it is used in a new year.
 */
@Composable
fun FirstLightPage() {
    val shell = LocalShell.current
    val calm = LocalCalm.current
    val glass = shell.glass
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    // The first day of the year this page is about: the one that comes, or the one that has just begun.
    val year = remember { shell.today.let { if (it.monthValue == 1) it.year else it.year + 1 } }
    var now by remember { mutableStateOf(shell.graph.now.local()) }
    LaunchedEffect(Unit) { while (true) { now = shell.graph.now.local(); delay(1000 - shell.graph.now.ms() % 1000) } }
    val begun = now.year >= year
    var up by remember { mutableStateOf(false) }
    var high by remember { mutableFloatStateOf(0f) }
    var footTop by remember { mutableFloatStateOf(0f) }
    val sun = remember { Animatable(.05f) }
    val stars = remember { Random(9).let { r -> List(70) { Star(r.nextFloat(), r.nextFloat() * .7f, .5f + r.nextFloat(), r.nextFloat() * 6) } } }
    // The stars twinkle until the sun has taken them away. After that nothing has to be drawn again.
    val t = seconds(running = !up || sun.isRunning)
    val signed by remember(year) { shell.store.year(year) }.live(null)
    val today = now.toLocalDate()

    LaunchedEffect(Unit) { if (!up) glass.waitBelow() }
    LaunchedEffect(begun) {
        if (!begun) return@LaunchedEffect
        shell.graph.settings.update { it.copy(seen = it.seen + lightKey(year)) }
        shell.haptics.play(Feeling.PASS)
    }

    // The glass ends a little above the middle, and the sun between it and the words.
    val r = min(min(glass.width, 480f) * .30f, glass.height * .155f)
    val y = glass.height * .335f
    val low = y + r
    val space = (if (footTop > 0) footTop else glass.height * .7f) - low
    val sunR = min(54f, space * .30f)

    fun rise() {
        val from = (.05f + glass.pulled.coerceIn(0f, 1.3f) * .42f).coerceAtMost(.6f)
        up = true
        scope.launch {
            sun.snapTo(from)
            glass.pullDone()
            glass.become(y, r, Light.DAWN, glow = .85f, aura = .5f, haze = .12f, speed = 3f)
            shell.haptics.play(Feeling.LAND)
            sun.animateTo(1f, tween(if (calm) 1 else 3600, easing = CubicBezierEasing(.16f, .7f, .2f, 1f)))
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { high = it.height / density }.drawBehind { dawn(if (up) sun.value else if (!begun) 0f else (.05f + glass.pulled.coerceIn(0f, 1.3f) * .42f).coerceAtMost(.6f), t.value, stars, low + space * .5f, sunR) }) {
        if (!up) Column(Modifier.align(Alignment.TopCenter).pullFade(glass).offset { IntOffset(0, (high * .20f * this.density).roundToInt()) }.padding(horizontal = 24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            Small(if (begun) Say.time(now.toLocalTime()) else "%02d:%02d:%02d".format(now.hour, now.minute, now.second), size = 17, figures = true)
            Headline("Bring the year", "into focus", size = 40, align = TextAlign.Center)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().onSizeChanged { footTop = high - it.height / density }
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp + bottomInset()).arrive(up, 1700),
            Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally,
        ) {
            if (up) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt("First light", type(38, 540, 1.1f, -.025f), Modifier.semantics { heading() }, Color.White, TextAlign.Center)
                    Small(
                        Say.longDate(today) + if (today.dayOfYear == 1) ". The first of ${today.lengthOfYear()}." else ". Day ${today.dayOfYear} of ${today.lengthOfYear()}.",
                        size = 17, color = Color.White.copy(alpha = .88f), align = TextAlign.Center,
                    )
                }
                val done = signed?.signed == true
                Pill(if (done) "Open day ${today.dayOfYear}" else "Open the year", Modifier.fillMaxWidth()) { if (done) shell.nav.start(Route.Today) else { shell.nav.start(Route.Today); shell.nav.go(Route.YearGoals(year)) } }
            }
        }
    }
    OverGlass {
        if (!up) Dome(
            if (begun) "Pull up the sun" else "The sun waits for midnight", glass, shell.haptics, enabled = begun,
            onTap = { shell.say(if (begun) "Pull it up" else "It comes up at midnight") },
        ) { rise() }
        else Column(Modifier.middleAt(glass.width / 2, y).arrive(up, 1100).clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
            Txt("${today.dayOfYear}", type((r * .66f).toInt().coerceIn(40, 76), 300, 1f, -.05f, figures = true).inGlass(), color = Color.White)
            Txt("of ${today.lengthOfYear()}", type(15, figures = true).inGlass(), Modifier.padding(top = 2.dp), Color.White.copy(alpha = .8f))
        }
    }
}

/** The first time the app is open in a new year, it starts with the first light. Not for someone who is new this year. */
@Composable
internal fun FirstOpenOfTheYear(shell: Shell) {
    val today = shell.today
    val first = shell.history.first
    val top = shell.nav.top
    LaunchedEffect(today, first, top) {
        if (today.monthValue != 1 || first == null || first.year >= today.year || lightKey(today.year) in shell.settings.seen) return@LaunchedEffect
        if (top == Route.Today) shell.nav.go(Route.FirstLight)
    }
}

/** From when the end of a year is worth a word on the Today and the Goals page, and until when a new one can still be signed. */
internal fun yearToSign(today: LocalDate): Int? = when {
    today.monthValue == 12 && today.dayOfMonth >= 25 -> today.year + 1
    today.monthValue == 1 -> today.year
    else -> null
}
