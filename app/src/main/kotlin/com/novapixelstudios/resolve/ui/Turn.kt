package com.novapixelstudios.resolve.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Look
import com.novapixelstudios.resolve.design.Part
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.DayEnd
import com.novapixelstudios.resolve.planner.History
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.QuarterBook
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.TargetState
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The key under which the app remembers that a quarter was opened, and the one for the plan that was signed for it. */
fun turnKey(q: Quarter) = "turn-${q.year}-${q.number}"
fun planKey(q: Quarter) = "plan-${q.year}-${q.number}"

/** One day is this far around the wheel. */
private const val DAY = (2 * PI / 365.25).toFloat()

/**
 * The year as a wheel that turns under the glass, with a mark for every day. Slide it to look at another quarter.
 *
 * With [opening] it comes from the middle of the last quarter and turns into the one that has just begun.
 */
@Composable
fun TurnPage(opening: Boolean) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val calm = LocalCalm.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glass = shell.glass
    val history = shell.history
    val today = shell.today
    val now = remember(today) { Quarter.of(today) }
    val stops = remember(now) { buildList { if (now.number == 1) add(now.before); for (q in 1..4) add(Quarter(now.year, q)) } }
    val base = now.start
    fun stopOf(q: Quarter): Float = ChronoUnit.DAYS.between(base, if (q == now) today else q.start).toFloat()

    val at = remember { Animatable(if (opening && !calm) -44f else stopOf(now)) }
    val shown by remember(stops) { derivedStateOf { Quarter.of(base.plusDays(floor(at.value + .2f).toLong())).coerceIn(stops.first(), stops.last()) } }
    val book = remember(history, shown) { QuarterBook.of(shown, history) }
    val turn = remember { spring<Float>(dampingRatio = .9f, stiffness = 17f) }
    val slide = remember { spring<Float>(dampingRatio = .86f, stiffness = 60f) }
    InLightOf(shown)

    LaunchedEffect(Unit) {
        if (!opening) return@LaunchedEffect
        shell.graph.settings.update { it.copy(seen = it.seen + turnKey(now)) }
        if (calm) return@LaunchedEffect
        delay(700)
        at.animateTo(stopOf(now), turn)
    }
    // A week that passes is felt a little, and a new quarter more than that.
    LaunchedEffect(Unit) {
        var week = floor(at.value / 7).toInt()
        var quarter = shown
        snapshotFlow { floor(at.value / 7).toInt() to shown }.collect { (w, q) ->
            if (q != quarter) { glass.shake(.05f); shell.haptics.play(if (opening && q == now) Feeling.LAND else Feeling.PASS) } else if (w != week) shell.haptics.play(Feeling.TICK)
            week = w
            quarter = q
        }
    }
    LaunchedEffect(shown, book) {
        glass.ease(Part.ARC, if (shown < now && book.days > 0) book.resolved / shown.days.toFloat() else 1f, 5f)
        glass.ease(Part.GLOW, if (shown > now) .35f else .9f, 5f)
    }

    val open = shell.aims.filter { it.target.quarter == shown && it.target.state == TargetState.ACTIVE }
    val left = ChronoUnit.DAYS.between(today, now.end).toInt()
    var card by remember { mutableStateOf<Bitmap?>(null) }
    val sharing = shell.aims.filter { it.target.quarter == shown }
    val ends = history.ends

    Hero(
        bar = { BackBar(if (opening) Say.date(today) else "${shown.year}") },
        foot = {
            val dates = "${Say.date(shown.start)} to ${Say.date(shown.end)}. ${shown.days} days"
            val (title, sub) = when {
                shown < now -> "${shown.name} is ${if (open.isEmpty()) "closed" else "over"}" to if (book.days > 0) said(book) else "$dates."
                shown > now -> "${shown.name} waits" to "$dates."
                opening -> "${shown.name} is open" to "$dates, 13 weeks."
                left == 0 -> "${shown.name} ends today" to said(book)
                left == 1 -> "${shown.name} ends tomorrow" to said(book)
                left < 14 -> "${shown.name} ends in $left days" to said(book)
                else -> "Week ${ChronoUnit.DAYS.between(now.start, today) / 7 + 1} of 13" to "${Say.days(left)} left in ${shown.name}"
            }
            Caption(title, sub, size = 34)
        },
        button = {
            when {
                open.any { closes(it, today) } -> Pill("Close ${shown.name}", Modifier.fillMaxWidth()) { shell.nav.go(Route.CloseQuarter(shown.year, shown.number)) }
                shown < now && book.days > 0 -> Pill("Share ${shown.name}", Modifier.fillMaxWidth(), Icons.Share) {
                    val quarter = shown
                    shell.later { card = withContext(Dispatchers.Default) { QuarterCard.draw(context, quarter, ends, sharing) } }
                }
                shown < now -> Pill("Back to ${now.name}", Modifier.fillMaxWidth()) { scope.launch { at.animateTo(stopOf(now), slide) } }
                planKey(shown) in shell.settings.seen && open.isNotEmpty() -> Pill("Your goals", Modifier.fillMaxWidth()) { shell.nav.start(Route.Goals) }
                else -> Pill("Plan ${shown.name}", Modifier.fillMaxWidth()) { shell.nav.go(Route.PlanQuarter(shown.year, shown.number)) }
            }
        },
        onTop = { room -> GlassNumber(shown.name, Modifier.middleAt(room.x, wheelY(room)).clearAndSetSemantics { }, size = (wheelR(room) * .54f).toInt().coerceIn(26, 60)) },
    ) { room ->
        val y = wheelY(room)
        val r = wheelR(room)
        val big = min(room.width, 480f) * 1.02f
        val measurer = rememberDrawnText()
        val ticks = remember(history, look, stops) { Ticks(stops, base, today, history, look) }
        val names = remember(measurer, stops, look) {
            stops.associate { it.start to measurer.measure(it.name, type(17, 560).copy(color = look.ink)) } +
                stops.flatMap { q -> listOf(1L, 2L).map { q.start.plusMonths(it) } + q.start }.distinct().associate { (it.plusDays(1)) to measurer.measure(Say.month(it.month).take(3), type(14, 450).copy(color = look.ink3)) }
        }
        LaunchedEffect(room) { glass.come(y, r, x = room.x, glow = .9f, aura = 1f) }
        Box(
            Modifier.fillMaxSize().drawBehind { wheel(ticks, names, at.value, room, y, r, big, look) }
                .semantics {
                    contentDescription = "The year"
                    stateDescription = shown.name
                    progressBarRangeInfo = ProgressBarRangeInfo(stops.indexOf(shown).toFloat(), 0f..stops.lastIndex.toFloat(), stops.size - 2)
                    setProgress { to -> scope.launch { at.animateTo(stopOf(stops[to.roundToInt().coerceIn(stops.indices)]), slide) }; true }
                }
                .pointerInput(room, stops) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val speed = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                        val from = at.value
                        var moved = 0f
                        val lifted = horizontalDrag(down.id) { change ->
                            speed.addPosition(change.uptimeMillis, change.position)
                            val dx = (change.position.x - down.position.x) / density
                            moved = max(moved, abs(dx))
                            scope.launch { at.snapTo((from - dx / (big * DAY)).coerceIn(stopOf(stops.first()) - 12, stopOf(stops.last()) + 40)) }
                            change.consume()
                        }
                        if (moved < 6) return@awaitEachGesture
                        val v = if (lifted) (-speed.calculateVelocity().x / density / (big * DAY)).coerceIn(-400f, 400f) else 0f
                        val aim = at.value + v * .28f
                        val to = stops.map(::stopOf).minBy { abs(it - aim) }
                        scope.launch { at.animateTo(to, slide, v) }
                    }
                },
        )
    }
    card?.let { picture -> SharePicture(picture, "${shown.name} ${shown.year}", "${shown.year}-${shown.name.lowercase()}") { card = null } }
}

private fun wheelR(room: Room): Float = min(min(room.width, 480f) * .27f, room.height * .27f)
private fun wheelY(room: Room): Float = room.top + room.height * .45f

/** The marks of the wheel, worked out once. */
private class Ticks(stops: List<Quarter>, private val base: LocalDate, today: LocalDate, history: History, look: Look) {
    class One(val long: Float, val wide: Float, val inner: Float, val color: Color, val date: LocalDate)

    private val from = stops.first().start.minusDays(60)
    private val all = List(ChronoUnit.DAYS.between(from, stops.last().end).toInt() + 60) { i ->
        val date = from.plusDays(i.toLong())
        val first = date.dayOfMonth == 1 && date.monthValue % 3 == 1
        val week = date.dayOfWeek == DayOfWeek.MONDAY
        val long = if (first) 58f else if (week) 38f else 25f
        when (history.ends[date].takeIf { date != today }) {
            DayEnd.RESOLVED -> One(long, 2f, 0f, look.lime, date)
            DayEnd.LEFT_OPEN, DayEnd.NOT_SIGNED -> One(long, 2f, 0f, look.ember, date)
            DayEnd.REST -> One(long, 2f, 0f, look.ink2.copy(alpha = .7f), date)
            else -> if (date == today) One(long, 5f, 8f, look.ember, date) else One(long, if (first) 2.6f else 2f, 0f, look.ink.copy(alpha = if (first) .72f else if (week) .32f else .17f), date)
        }
    }
    private val shift = ChronoUnit.DAYS.between(from, base).toInt()

    /** The mark [day] days after the start of this quarter. */
    fun on(day: Int): One? = all.getOrNull(day + shift)
}

private fun DrawScope.wheel(ticks: Ticks, names: Map<LocalDate, TextLayoutResult>, day: Float, room: Room, y: Float, r: Float, big: Float, look: Look) {
    val px = density
    val middle = Offset(room.x * px, (y + big) * px)
    val half = asin(min(1f, (room.width / 2 + 30) / big))
    val span = ceil(half / DAY).toInt()
    for (i in floor(day - span).toInt()..ceil(day + span).toInt()) {
        val tick = ticks.on(i) ?: continue
        val a = (i - day) * DAY
        val s = sin(a)
        val c = cos(a)
        // Next to words the wheel ends softly, and under the number in the glass it steps back.
        val x = room.x + big * s
        val edge = soft(0f, 46f, min(x, room.width - x) + if (room.width * px >= size.width - 1) 60f else 0f)
        val drop = big * (1 - c)
        val inside = 1 - soft(r * .62f, r * .98f, hypot(big * s, drop))
        val alpha = edge * (1 - .84f * inside)
        if (alpha < .02f) continue
        val outer = big + 28 - tick.inner
        val inner = outer - tick.long
        drawLine(
            tick.color.copy(alpha = tick.color.alpha * alpha), Offset(middle.x + inner * s * px, middle.y - inner * c * px), Offset(middle.x + outer * s * px, middle.y - outer * c * px),
            tick.wide * px, StrokeCap.Round,
        )
        val word = names[tick.date] ?: continue
        val name = tick.date.dayOfMonth == 1
        val at = if (name) big + 46 else big - 34
        // Under the glass a word would only be a smudge.
        val clear = alpha * soft(r * 1.05f, r * 1.5f, hypot(big * s, drop))
        if (clear < .02f) continue
        val place = Offset(middle.x + at * s * px, middle.y - at * c * px)
        rotate((a * 180 / PI).toFloat(), place) { drawText(word, alpha = clear, topLeft = Offset(place.x - if (name) word.size.width / 2f else 0f, place.y - if (name) word.size.height.toFloat() else 0f)) }
    }
}

/** The first time the app is open in a new quarter, it turns into it. The first quarter has the first light for that. */
@Composable
internal fun FirstOpenOfTheQuarter(shell: Shell) {
    val today = shell.today
    val first = shell.history.first
    val top = shell.nav.top
    LaunchedEffect(today, first, top) {
        val quarter = Quarter.of(today)
        if (quarter.number == 1 || first == null || first >= quarter.start || turnKey(quarter) in shell.settings.seen) return@LaunchedEffect
        if (top == Route.Today) shell.nav.go(Route.Turn(opening = true))
    }
}
