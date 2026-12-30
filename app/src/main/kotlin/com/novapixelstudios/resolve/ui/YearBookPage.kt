package com.novapixelstudios.resolve.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Look
import com.novapixelstudios.resolve.design.Part
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.glassBall
import com.novapixelstudios.resolve.design.rememberRingArt
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.BestHours
import com.novapixelstudios.resolve.planner.DayEnd
import com.novapixelstudios.resolve.planner.GoalState
import com.novapixelstudios.resolve.planner.History
import com.novapixelstudios.resolve.planner.Hour
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.TargetState
import com.novapixelstudios.resolve.planner.YearBook
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the pages of a year are about. A year with little in it has fewer of them. */
enum class BookPage { CLOSED, CHAIN, FOCUS, HOURS, STUBBORN, GOALS }

fun yearPages(book: YearBook): List<BookPage> = buildList {
    if (book.closed > 0) add(BookPage.CLOSED)
    if (book.longest != null) add(BookPage.CHAIN)
    if (book.total.minutes > 0) add(BookPage.FOCUS)
    if (book.best != null) add(BookPage.HOURS)
    if (book.stubborn != null) add(BookPage.STUBBORN)
    if (book.goals.isNotEmpty()) add(BookPage.GOALS)
}

/** What a year came to, or null while it is being read. */
@Composable
fun rememberYearBook(year: Int): YearBook? {
    val shell = LocalShell.current
    val items by remember(year) { shell.store.items(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)) }.live(null)
    val list = items ?: return null
    return remember(list, shell.history, shell.aims, year) {
        val goals = shell.aims.filter { it.goal.year == year && it.goal.state != GoalState.RELEASED }.groupBy { it.goal.id }.values.map { of ->
            val kept = of.filter { it.target.state != TargetState.RELEASED }
            val parts = kept.map { (it.done / it.target.amount).toFloat() }
            // A goal that got there in the end landed, however long it took.
            val last = kept.maxByOrNull { it.target.quarter }?.let { (it.done / it.target.amount).toFloat() } ?: 0f
            YearBook.landing(of.first().goal.title, if (last >= 1 || of.first().goal.state == GoalState.LANDED) listOf(1f) else parts)
        }
        YearBook.of(year, shell.history, list, goals, BestHours.of(list, shell.graph.now::localAt))
    }
}

private fun partOfDay(hour: Int) = when (hour) { in 4..11 -> "in the morning"; in 12..16 -> "in the afternoon"; in 17..21 -> "in the evening"; else -> "at night" }
private fun ofTen(h: Hour): String = "${Say.count(((h.part ?: 0f) * 10).toInt().coerceIn(0, 10))} of ten"

/** The words of one page: two lines, and one under them. */
private fun words(book: YearBook, page: BookPage): Triple<String, String, String> = when (page) {
    BookPage.CLOSED -> {
        val missed = book.outOf - book.closed - book.rested
        val rest = listOfNotNull(
            book.rested.takeIf { it > 0 }?.let { "${Say.count(it)} ${if (it == 1) "was" else "were"} for rest" },
            missed.takeIf { it > 0 }?.let { "${Say.count(it).let { w -> if (book.rested > 0) w.lowercase() else w }} ${if (it == 1) "was" else "were"} missed" },
        )
        Triple("You closed ${Say.days(book.closed)},", "out of ${book.outOf}", if (rest.isEmpty()) "Every single one." else rest.joinToString(", ") + ".")
    }
    BookPage.CHAIN -> book.longest!!.let {
        Triple("Your longest chain,", "${Say.shortDate(it.from)} to ${Say.shortDate(it.to)}", when (it.spares) { 0 -> "Not one day missing."; 1 -> "One missed day. A spare link held it."; else -> "${Say.count(it.spares)} missed days. The spares held it." })
    }
    BookPage.FOCUS -> {
        val hours = book.total.minutes / 60
        val days = hours / 24
        Triple(
            if (hours >= 2) "$hours hours of focus," else "${Say.minutes(book.total.minutes)} of focus,", if (days >= 2) "$days whole days" else "${Say.things(book.total.done).lowercase()} done",
            book.brightest?.let { "${Say.month(it)} was your brightest month." } ?: "On ${Say.days(book.total.active)}.",
        )
    }
    BookPage.HOURS -> {
        val best = book.best!!
        val top = best.map { book.hours[it] }.maxBy { it.part ?: 0f }
        val low = book.hours.filter { it.part != null && it.hour !in best }.minByOrNull { it.part!! }
        Triple("You finish things", partOfDay(top.hour), "${ofTen(top)} at ${Say.time(LocalTime.of(top.hour, 0))}." + (low?.takeIf { it.part!! < top.part!! }?.let { " ${ofTen(it)} at ${Say.time(LocalTime.of(it.hour, 0))}." } ?: ""))
    }
    BookPage.STUBBORN -> book.stubborn!!.let {
        Triple(if (it.moves == 2) "You moved it twice." else "You moved it ${it.moves} times.", it.took?.let { t -> "It took ${if (t == 1) "one minute" else if (t < 60) "$t minutes" else Say.minutes(t)}." } ?: "Then you did it.", "“${it.title}”, done on ${Say.date(it.done)}.")
    }
    BookPage.GOALS -> {
        val n = book.goals.size
        val landed = book.goals.count { it.landed }
        Triple(
            when { landed == 0 -> if (n == 1) "Your goal" else "${Say.count(n)} goals,"; landed == n -> if (n == 1) "Your goal" else "All ${Say.count(n).lowercase()}"; else -> "${Say.count(landed)} of ${Say.count(n).lowercase()}" },
            when { landed == 0 -> if (n == 1) "is still on its way" else "still on their way"; landed == n && n == 1 -> "landed"; else -> "goals landed" },
            if (landed == n) "Next year can start from here." else "What is left can come with you to ${book.year + 1}.",
        )
    }
}

private const val PAGE = 6.5f

/** A year in up to six pages. They turn by themselves. A finger on the page holds it. */
@Composable
fun YearBookPage(year: Int) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val calm = LocalCalm.current
    val context = LocalContext.current
    val book = rememberYearBook(year) ?: return
    val pages = remember(book) { yearPages(book) }
    if (pages.isEmpty()) return Page { BackBar("$year"); Headline("Nothing closed", "in $year"); Small("A year book needs at least one day.", size = 16) }
    var at by remember { mutableIntStateOf(0) }
    val page = pages[at.coerceAtMost(pages.lastIndex)]
    val last = at == pages.lastIndex
    var t by remember { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    var card by remember { mutableStateOf<Bitmap?>(null) }
    // Someone who listens to the page turns it by hand.
    val byHand = calm || remember { context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }
    LaunchedEffect(at) {
        t = if (calm) PAGE else 0f
        var before = withFrameNanos { it }
        // The last page stays, and once its drawing is done there is nothing left to move.
        while (!calm && !(last && t > PAGE)) withFrameNanos { now ->
            if (!held) t += (now - before) / 1e9f
            before = now
            if (t > PAGE && !last && !byHand && card == null) at++
        }
    }
    fun turn(by: Int) { val to = (at + by).coerceIn(0, pages.lastIndex); if (to != at) { at = to; shell.tick() } }

    val art = rememberRingArt()
    val measurer = rememberDrawnText()
    val (light, strong, sub) = remember(book, page) { words(book, page) }
    Box(
        Modifier.fillMaxSize().pointerInput(pages) {
            detectTapGestures(onPress = { held = true; tryAwaitRelease(); held = false }) { turn(if (it.x < size.width * .32f) -1 else 1) }
        },
    ) {
        Hero(
            bar = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                        for (i in pages.indices) Box(
                            Modifier.weight(1f).height(3.dp).drawBehind {
                                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                                drawRoundRect(look.track, cornerRadius = r)
                                val full = if (i < at || (i == at && (last || byHand))) 1f else if (i == at) (t / PAGE).coerceIn(0f, 1f) else 0f
                                if (full > 0) drawRoundRect(look.ink, size = Size(size.width * full, size.height), cornerRadius = r)
                            },
                        )
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, androidx.compose.ui.Alignment.CenterVertically) {
                        Txt("$year", Type.title)
                        RoundButton(Icons.Close, "Close", iconSize = 21.dp) { shell.nav.back() }
                    }
                }
            },
            gap = 12.dp,
            foot = {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 136.dp).semantics { customActions = listOf(CustomAccessibilityAction("Next page") { turn(1); true }, CustomAccessibilityAction("Page before") { turn(-1); true }) },
                    Arrangement.spacedBy(12.dp),
                ) {
                    Headline(light, strong, size = if (shell.glass.width < 380) 32 else 36)
                    Small(sub, size = 17)
                }
                if (last) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    SoftPill("Share it", Modifier.weight(1f), Icons.Share.takeIf { LocalDensity.current.fontScale < 1.3f }, 58.dp) { shell.later { card = withContext(Dispatchers.Default) { yearCard(context, book, shell.history) } } }
                    Pill("On to ${year + 1}", Modifier.weight(1.4f)) { shell.nav.swap(Route.YearGoals(year + 1)) }
                }
            },
            onTop = { room ->
                val big = bigOf(room)
                val number = when (page) {
                    BookPage.CLOSED -> "${book.closed}" to if (book.closed == 1) "day" else "days"
                    BookPage.CHAIN -> "${book.longest!!.run}" to "days in a row"
                    BookPage.HOURS -> Say.time(LocalTime.of(book.best!!.map { book.hours[it] }.maxBy { it.part ?: 0f }.hour, 0)) to "your hour"
                    else -> null
                }
                if (number != null) GlassNumber(
                    number.first, sub = number.second, size = if (page == BookPage.HOURS) (big * .25f).toInt().coerceIn(26, 38) else (big * .42f).toInt().coerceIn(36, 66),
                    modifier = Modifier.middleAt(room.x, room.y).clearAndSetSemantics { },
                )
            },
        ) { room ->
            val big = bigOf(room)
            LaunchedEffect(room, page) {
                val glass = shell.glass
                when (page) {
                    BookPage.CLOSED -> { glass.come(room.y, big * .62f, Light.LIME, book.closed / book.outOf.coerceAtLeast(1).toFloat(), aura = .5f, x = room.x, sweep = true) }
                    BookPage.CHAIN -> glass.come(room.y, big * .74f, Light.LIME, glow = .3f, aura = .5f, x = room.x)
                    BookPage.HOURS -> glass.come(room.y, big * .60f, Light.LIME, arc = 0f, glow = 0f, aura = .3f, x = room.x)
                    else -> { glass.hide(); glass.ease(Part.GLOW, 0f, 9f) }
                }
            }
            Box(
                Modifier.fillMaxSize().drawBehind {
                    when (page) {
                        BookPage.CLOSED -> drawIntoCanvas { yearMarks(it.nativeCanvas, shell.history, year, room.x, room.y, big, density, look, (t / 1.4f).coerceAtMost(1f)) }
                        BookPage.CHAIN -> {
                            val n = book.longest!!.run.coerceIn(3, 90)
                            drawIntoCanvas { art.bracelet(it.nativeCanvas, room.x, room.y, big * .95f / (1 + 1.4f * sin(PI.toFloat() / n) * .5f), n, density, t / 1.5f * n, min(t, 30f) * .03f) }
                        }
                        BookPage.FOCUS -> field(measurer, look, shell.history, year, room, t)
                        BookPage.HOURS -> dayDial(measurer, look, book.hours, book.best!!, room.x, room.y, big * .60f, soft(t / .9f))
                        BookPage.STUBBORN -> hops(measurer, look, book, room, soft(t / 1.7f))
                        BookPage.GOALS -> landings(measurer, look, book, room, t)
                    }
                },
            )
        }
    }
    card?.let { picture -> SharePicture(picture, "My $year: ${Say.days(book.closed)} closed", "$year") { card = null } }
}

private fun bigOf(room: Room): Float = min(min(room.width, 480f) * .44f, room.height * .46f)

// ---- the drawings

/** Every day of a year as a mark in a circle: lime is closed, ember was missed, grey was for rest. */
internal fun yearMarks(c: Canvas, history: History, year: Int, x: Float, y: Float, radius: Float, px: Float, look: Look, shown: Float = 1f) {
    val first = LocalDate.of(year, 1, 1)
    val total = first.lengthOfYear()
    val quarters = (1..4).map { Quarter(year, it).start.dayOfYear - 1 }
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = (radius / 100f).coerceAtLeast(1.2f) * px }
    for (i in 0 until total) {
        val end = history.ends[first.plusDays(i.toLong())].takeIf { i < total * shown }
        val a = (i.toDouble() / total * 2 * PI - PI / 2).toFloat()
        p.color = when (end) {
            DayEnd.RESOLVED -> look.lime.toArgb()
            DayEnd.LEFT_OPEN, DayEnd.NOT_SIGNED -> look.ember.toArgb()
            DayEnd.REST -> look.ink3.toArgb()
            DayEnd.TODAY -> look.ink.toArgb()
            else -> look.track.toArgb()
        }
        val long = if (i in quarters) radius * .09f else radius * .06f
        c.drawLine((x + (radius - long) * cos(a)) * px, (y + (radius - long) * sin(a)) * px, (x + radius * cos(a)) * px, (y + radius * sin(a)) * px, p)
    }
}

/** The year as twelve lines of days, brighter where more time went in. */
private fun DrawScope.field(measurer: TextMeasurer, look: Look, history: History, year: Int, room: Room, t: Float) {
    val wide = min(room.width - 40, 480f)
    val c = (wide - 18) / 31
    val row = min(c + 6.5f, room.height / 12.2f)
    val r = min(c * .41f, row * .41f)
    val x0 = room.x - wide / 2
    val y0 = room.y - row * 6
    val most = (1..366).maxOf { history.work(LocalDate.ofYearDay(year, it.coerceAtMost(LocalDate.of(year, 1, 1).lengthOfYear())))?.minutes ?: 0 }.coerceAtLeast(1)
    for (m in Month.entries) {
        val y = (y0 + (m.value - 1) * row + row / 2)
        val name = measurer.measure(m.name.take(1), type(12, 450))
        drawText(name, look.ink3, Offset(x0.dp.toPx(), y.dp.toPx() - name.size.height / 2f))
        val come = soft((t - m.value * .07f) / .5f)
        for (d in 1..LocalDate.of(year, m, 1).lengthOfMonth()) {
            val minutes = history.work(LocalDate.of(year, m, d))?.minutes ?: 0
            val at = Offset((x0 + 18 + (d - 1) * c + c / 2).dp.toPx(), y.dp.toPx())
            if (minutes == 0) drawCircle(look.track, r.dp.toPx(), at, alpha = 1f)
            else drawCircle(look.ember, r.dp.toPx(), at, alpha = (.25f + .75f * minutes / most) * come)
        }
    }
}

/** The 24 hours as bars around the glass. A bar is as long as the share of things that get done in that hour. */
internal fun DrawScope.dayDial(measurer: TextMeasurer, look: Look, hours: List<Hour>, best: IntRange, x: Float, y: Float, r: Float, grow: Float, on: Int? = null) {
    val c = Offset(x.dp.toPx(), y.dp.toPx())
    for (h in hours) {
        val a = (h.hour / 24.0 * 2 * PI - PI / 2).toFloat()
        val way = Offset(cos(a), sin(a))
        val part = h.part ?: 0f
        val from = (r + 13).dp.toPx()
        val to = (r + 13 + 5 + part * grow * r * .42f).dp.toPx()
        val lit = h.hour in best
        if (lit && look.dark) drawLine(look.lime.copy(alpha = .20f), c + way * from, c + way * to, 16.dp.toPx(), StrokeCap.Round)
        drawLine(
            when { h.hour == on -> look.ink; lit -> look.lime; part > 0 -> look.ink.copy(alpha = .32f); else -> look.track }, c + way * from, c + way * to, 7.dp.toPx(), StrokeCap.Round,
        )
    }
    for (h in listOf(0, 6, 12, 18)) {
        val a = (h / 24.0 * 2 * PI - PI / 2).toFloat()
        val far = maxOf(hours[h].part ?: 0f, hours[(h + 1) % 24].part ?: 0f, hours[(h + 23) % 24].part ?: 0f)
        val q = r + 34 + far * r * .42f
        val text = measurer.measure("%02d".format(h), type(12, 480, figures = true))
        drawText(text, look.ink3, Offset((x + q * cos(a)).dp.toPx() - text.size.width / 2f, (y + q * sin(a)).dp.toPx() - text.size.height / 2f))
    }
}

/** One thing that jumped from day to day, until it landed. */
private fun DrawScope.hops(measurer: TextMeasurer, look: Look, book: YearBook, room: Room, k: Float) {
    val it = book.stubborn ?: return
    val n = it.moves.coerceIn(2, 14)
    val wide = min(room.width - 40, 480f)
    val x0 = room.x - wide / 2
    val base = room.y + 44
    val step = (wide - 34) / n
    val path = Path().apply {
        moveTo((x0 + 6).dp.toPx(), base.dp.toPx())
        for (i in 0 until n) {
            val a = x0 + 6 + i * step
            val h = 34 + 78 * kotlin.math.abs(sin(i * 1.9f + .6f))
            cubicTo((a + step * .2f).dp.toPx(), (base - h * 1.3f).dp.toPx(), (a + step * .8f).dp.toPx(), (base - h * 1.3f).dp.toPx(), (a + step).dp.toPx(), base.dp.toPx())
        }
    }
    drawLine(look.line, Offset(x0.dp.toPx(), (base + 2).dp.toPx()), Offset((x0 + wide).dp.toPx(), (base + 2).dp.toPx()), 1.5.dp.toPx())
    val measure = PathMeasure().apply { setPath(path, false) }
    val part = Path()
    measure.getSegment(0f, measure.length * k, part, true)
    drawPath(part, look.violet, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round))
    for (i in 0 until n) if (k >= i / n.toFloat()) drawCircle(look.violet, 3.6.dp.toPx(), Offset((x0 + 6 + i * step).dp.toPx(), base.dp.toPx()))
    if (k > .97f) {
        val at = Offset((x0 + wide - 24).dp.toPx(), (base - 12).dp.toPx())
        drawCircle(look.lime, 14.dp.toPx(), at, style = Stroke(6.dp.toPx()))
        drawCircle(Color(0xFFFBFFE8), 14.dp.toPx(), at, style = Stroke(1.6.dp.toPx()))
    }
    val from = measurer.measure(Say.date(it.first), type(13, 450))
    val to = measurer.measure(Say.date(it.done), type(13, 450))
    drawText(from, look.ink3, Offset(x0.dp.toPx(), (base + 14).dp.toPx()))
    drawText(to, look.ink3, Offset((x0 + wide).dp.toPx() - to.size.width, (base + 14).dp.toPx()))
}

/** The goals as balls of glass. A full ring landed. */
private fun DrawScope.landings(measurer: TextMeasurer, look: Look, book: YearBook, room: Room, t: Float) {
    val goals = book.goals.take(5)
    val wide = min(room.width, 480f)
    val places: List<Pair<Float, Float>> = when (goals.size) {
        1 -> listOf(0f to 0f)
        2 -> listOf(-1f to 0f, 1f to 0f)
        3 -> listOf(-1f to -.95f, 1f to -.95f, 0f to .95f)
        4 -> listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f)
        else -> listOf(-1f to -1.1f, 1f to -1.1f, 0f to 0f, -1f to 1.1f, 1f to 1.1f)
    }
    val r = when (goals.size) { 1 -> min(wide * .30f, room.height * .42f); 5 -> min(wide * .16f, room.height * .165f); else -> min(wide * .19f, room.height * .22f) }
    val gap = if (goals.size == 5) r * 1.35f else r * 1.14f
    goals.forEachIndexed { i, goal ->
        val k = ((t - i * .18f) / .9f).coerceIn(0f, 1f)
        val x = room.x + places[i].first * gap
        val y = room.y + places[i].second * gap
        glassBall(x, y, r, if (goal.landed) Light.LIME else look.accent.light, goal.part.coerceIn(0f, 1f) * soft(k), k, min(1f, k * 2), look.dark)
        val text = measurer.measure(goal.title, type((r * .19f).toInt().coerceIn(11, 18), 540, 1.2f).copy(textAlign = TextAlign.Center), maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, constraints = androidx.compose.ui.unit.Constraints(maxWidth = (r * 1.36f).dp.roundToPx()))
        drawText(text, look.ink, Offset(x.dp.toPx() - text.size.width / 2f, y.dp.toPx() - text.size.height / 2f), alpha = max(0f, k * 2 - 1))
    }
}

private fun yearCard(context: Context, book: YearBook, history: History): Bitmap = Poster(context).run {
    glow(540f, 450f, 640f, 0xFFBED660.toInt(), 52)
    yearMarks(canvas, history, book.year, 180f, 150f, 107f, 3f, Look.Dark)
    centred("${book.closed}", 510f, 200f, 300, track = -.04f)
    centred(if (book.closed == 1) "day closed" else "days closed", 584f, 42f, 450, Poster.INK2)
    centred("My ${book.year}", 924f, 58f, 540, track = -.01f)
    val hours = book.total.minutes / 60
    centred(listOfNotNull(if (hours > 0) "$hours ${if (hours == 1) "hour" else "hours"} of focus" else null, book.longest?.let { "${it.run} days in a row" }).joinToString(", ").ifEmpty { "RESOLVE" }, 988f, 37f, 450, Poster.INK2)
    picture
}
