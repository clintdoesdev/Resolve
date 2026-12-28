package com.novapixelstudios.resolve.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Bead
import com.novapixelstudios.resolve.design.Divider
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Fit
import com.novapixelstudios.resolve.design.Hoop
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.LinkRow
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Part
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.rememberRingArt
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.design.weave
import com.novapixelstudios.resolve.guide.FirstTime
import com.novapixelstudios.resolve.guide.Guide
import com.novapixelstudios.resolve.planner.Chain
import com.novapixelstudios.resolve.planner.DayEnd
import com.novapixelstudios.resolve.planner.History
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Link
import com.novapixelstudios.resolve.planner.LinkKind
import com.novapixelstudios.resolve.planner.Say
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

val LinkKind.bead: Bead
    get() = when (this) {
        LinkKind.DONE, LinkKind.MENDED -> Bead.DONE
        LinkKind.REST -> Bead.REST
        LinkKind.SPARE -> Bead.SPARE
        LinkKind.MISSED -> Bead.MISSED
        LinkKind.TODAY -> Bead.TODAY
    }

/** "12 days in a row". */
fun inARow(n: Int): String = when (n) { 0 -> "No days in a row"; 1 -> "1 day in a row"; else -> "${Say.days(n)} in a row" }

/** The last seven days as links, oldest first. A day before the first one is an empty ring. */
fun Chain.week(today: LocalDate): List<Bead> = (6L downTo 0L).map { on(today.minusDays(it))?.kind?.bead ?: if (it == 0L) Bead.TODAY else Bead.AHEAD }

/** The first letters of those seven days. */
fun weekLetters(today: LocalDate): String = (6L downTo 0L).joinToString("") { today.minusDays(it).dayOfWeek.name.take(1) }

/** How much of today has its answer. */
fun partOf(items: List<Item>): Float = if (items.isEmpty()) 0f else items.count { it.state.answered } / items.size.toFloat()

/** The number inside the glass, and a word under it. */
@Composable
fun GlassNumber(text: String, modifier: Modifier = Modifier, sub: String = "", size: Int = 76, subSize: Int = 15) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    Txt(text, type(size, 300, 1f, -.05f, figures = true).inGlass(), lines = 1)
    if (sub.isNotEmpty()) Txt(sub, type(subSize, figures = true).inGlass(), Modifier.padding(top = 2.dp), LocalLook.current.ink2, lines = 1)
}

/** One number of three on the dark slab. */
@Composable
fun Stat(value: String, name: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val look = LocalLook.current
    Column(
        modifier.then(if (onClick != null) Modifier.press("$name, $value", onClick = onClick) else Modifier.clearAndSetSemantics { contentDescription = "$name, $value" }).heightIn(min = 52.dp),
        Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Txt(value, type(24, 560, 1.1f, figures = true), color = look.slabInk, lines = 1)
        Fit(name, type(14), color = look.slabInk2)
    }
}

@Composable
fun StatSlab(vararg stats: Triple<String, String, (() -> Unit)?>) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().surface(RoundedCornerShape(30.dp), look.slab).padding(horizontal = 10.dp, vertical = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        stats.forEachIndexed { i, (value, name, go) ->
            if (i > 0) Divider(Modifier.width(1.dp).height(44.dp), look.slabLine)
            Stat(value, name, Modifier.weight(1f), go)
        }
    }
}

/** The days on the rail: everything since the first one, and a week ahead that is still empty. */
internal class Rail(val links: List<Link>, private val today: LocalDate, ahead: Int = 7) {
    val last = links.lastIndex.coerceAtLeast(0)
    val end = last + ahead
    fun bead(i: Int): Bead = links.getOrNull(i)?.kind?.bead ?: Bead.AHEAD
    fun date(i: Int): LocalDate = today.plusDays((i - last).toLong())
}

/** The chain. Each day is a link, and the glass holds one of them. Slide to look back. */
@Composable
fun StreakPage() {
    val shell = LocalShell.current
    val calm = LocalCalm.current
    val history = shell.history
    val chain = history.chain
    val today = shell.today
    val items by remember(today) { shell.store.items(today) }.live(emptyList())
    val part = partOf(items)
    val rail = remember(history) { Rail(chain.links, today) }
    val art = rememberRingArt()
    val scope = rememberCoroutineScope()
    val at = remember { Animatable(rail.last - if (calm) 0f else 3.4f) }
    val here by remember(rail) { derivedStateOf { at.value.roundToInt().coerceIn(0, rail.last) } }
    val turn = remember { spring<Float>(dampingRatio = .79f, stiffness = 90f) }
    // Comes to rest on today, also when the days are only read after the page is there.
    LaunchedEffect(rail.last) { if (rail.last > 0) { if (abs(at.value - rail.last) > 6) at.snapTo(rail.last - 3.4f); at.animateTo(rail.last.toFloat(), turn) } }

    FirstTime("streak", Guide.Sliding, ready = rail.last > 0)
    Hero(
        bar = { BackBar("Streak") { RoundButton(Icons.Share, "Milestones to share", iconSize = 20.dp) { shell.nav.go(Route.Milestones()) } } },
        foot = {
            val (title, sub) = remember(history, here, items) { told(history, rail.date(here), today) }
            Caption(title, sub)
            StatSlab(
                Triple("${chain.best}", "Best", { shell.nav.go(Route.Milestones()) }),
                Triple("${chain.spares}", "Spare links", { shell.nav.go(Route.Spares) }),
                Triple("${history.total(LocalDate.of(today.year, 1, 1), today).active}", "Active days", { shell.nav.go(Route.Activity) }),
            )
        },
        button = { Pill("See how active you are", Modifier.fillMaxWidth()) { shell.nav.go(Route.Activity) } },
        onTop = { room ->
            val near by remember(rail) { derivedStateOf { 1 - soft(.10f, .5f, abs(at.value - here)) } }
            val n = rail.links.getOrNull(here)?.run ?: 0
            GlassNumber("$n", size = (glassOf(room) * .69f).toInt().coerceIn(28, 76), modifier = Modifier.middleAt(room.x, room.y - 4).graphicsLayer { alpha = .25f + .75f * near }.clearAndSetSemantics { })
        },
    ) { room ->
        val r = glassOf(room)
        val y = room.y - 4
        LaunchedEffect(room) { shell.glass.come(y, r, glow = 0f, x = room.x) }
        LaunchedEffect(room, rail, part) {
            var before = -1
            snapshotFlow { at.value }.collect { p ->
                val i = p.roundToInt().coerceIn(0, rail.last)
                val glass = shell.glass
                val (light, glow, arc) = when (rail.bead(i)) {
                    Bead.DONE -> Triple(Light.LIME, 1f, 1f)
                    Bead.TODAY -> Triple(glass.accent, 1f, part)
                    Bead.REST -> Triple(Light.PEARL, .28f, 1f)
                    Bead.SPARE -> Triple(Light.PEARL, .5f, 1f)
                    else -> Triple(glass.accent, .16f, .9f)
                }
                if (i != before) {
                    glass.light(light)
                    glass.set(Part.ARC, arc)
                    if (before >= 0 && at.isRunning) shell.haptics.play(Feeling.TICK)
                    before = i
                }
                glass.ease(Part.GLOW, glow * (1 - soft(.10f, .5f, abs(p - i))), 14f)
            }
        }
        Box(
            Modifier.fillMaxSize().fadeSides(room.width).drawBehind { weave(art, hoops(at.value, rail, room.x, y, r * .835f, (room.width * .078f).coerceIn(24f, 33f), room.width, part)) }
                .semantics {
                    contentDescription = "Your days"
                    stateDescription = "${Say.longDate(rail.date(here))}, ${rail.links.getOrNull(here)?.run ?: 0} in a row"
                    progressBarRangeInfo = ProgressBarRangeInfo(here.toFloat(), 0f..rail.last.toFloat().coerceAtLeast(1f), (rail.last - 1).coerceAtLeast(0))
                    setProgress { to -> scope.launch { at.animateTo(to.coerceIn(0f, rail.last.toFloat()), turn) }; true }
                }
                .pointerInput(rail, room) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val speed = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                        val from = at.value
                        var moved = 0f
                        val lifted = horizontalDrag(down.id) { change ->
                            speed.addPosition(change.uptimeMillis, change.position)
                            val dx = (change.position.x - down.position.x) / density
                            moved = max(moved, abs(dx))
                            scope.launch { at.snapTo((from - dx / 62).coerceIn(-.4f, rail.last + .4f)) }
                            change.consume()
                        }
                        val v = if (lifted) -speed.calculateVelocity().x / density / 62 else 0f
                        val to = if (moved < 6) at.value + (down.position.x / density - room.x) / 66 else at.value + v.coerceIn(-30f, 30f) * .22f
                        scope.launch { at.animateTo(to.roundToInt().coerceIn(0, rail.last).toFloat(), turn, v.coerceIn(-30f, 30f)) }
                    }
                },
        )
    }
}

/** Where every ring is when the rail stands at [p]. The one in the middle is as big as the glass, and gives way to it. */
internal fun hoops(p: Float, rail: Rail, x: Float, y: Float, big: Float, small: Float, width: Float, part: Float): List<Hoop> {
    fun near(u: Float) = exp(-(u / .6f) * (u / .6f))
    fun radius(u: Float) = small + (big - small) * near(u)
    // Small links cross cleanly. The big one keeps its neighbours out of the glass.
    fun gap(i: Int, j: Int) = (radius(i - p) + radius(j - p)) * between(.705f, .82f, max(near(i - p), near(j - p)))
    val first = floor(p).toInt()
    val side = ceil(width / 2 / (small * 1.43f)).toInt() + 1
    val place = HashMap<Int, Float>().apply { put(first, 0f) }
    for (i in first until first + side) place[i + 1] = place.getValue(i) + gap(i, i + 1)
    for (i in first downTo first - side + 1) place[i - 1] = place.getValue(i) - gap(i, i - 1)
    val shift = (p - first) * place.getValue(first + 1)
    return (first - side..first + side).filter { it in 0..rail.end }.mapNotNull { i ->
        val at = x + place.getValue(i) - shift
        if (at < -small * 2 || at > width + small * 2) return@mapNotNull null
        Hoop(rail.bead(i), at, y, radius(i - p), alpha = soft(.18f, .6f, abs(i - p)), arc = part)
    }
}

private fun glassOf(room: Room): Float = min(room.width * .285f, room.height * .40f).coerceAtMost(150f)

/**
 * The chain gets fainter towards both sides of the screen, or ends at [width] when something else begins there. The whole of
 * it, so that no link shines through another.
 */
internal fun Modifier.fadeSides(width: Float = Float.MAX_VALUE): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val faint = Color.Black.copy(alpha = .3f)
    val end = min(width * density, size.width)
    drawRect(Brush.horizontalGradient(0f to faint, .26f to Color.Black, .74f to Color.Black, 1f to if (end < size.width) Color.Transparent else faint, endX = end), blendMode = BlendMode.DstIn)
}

/** What the page says about one day. */
private fun told(history: History, date: LocalDate, today: LocalDate): Pair<String, String> {
    val chain = history.chain
    val link = chain.on(date)
    if (date == today) {
        val mend = chain.mendable
        return inARow(chain.now) to when {
            link?.kind == LinkKind.REST -> "Rest day. The chain holds."
            link?.kind == LinkKind.DONE -> if (chain.now >= chain.best) "That is your best" else "Your best is ${chain.best}"
            mend != null -> "Keep every must ${if (chain.now == 0) "today and tomorrow" else "today"}, and your ${Say.days(mend)} come back"
            chain.now == 0 -> "Close today, and it starts"
            else -> "Close today to make it ${chain.now + 1}"
        }
    }
    val work = history.work(date)
    val before = chain.on(date.minusDays(1))?.run ?: 0
    val ended = if (before > 0) " ${Say.days(before)} ended here." else ""
    return Say.longDate(date) to when (link?.kind) {
        null -> ""
        LinkKind.MISSED -> (if (history.ends[date] == DayEnd.NOT_SIGNED) "Nothing was signed." else "${Say.things(work?.open ?: 0)} left open.") + ended
        LinkKind.SPARE -> "Missed. A spare link took its place."
        LinkKind.MENDED -> "Missed, and mended by the days after it."
        LinkKind.REST -> "Rest day. The chain holds."
        else -> "Day ${link.run}. ${Say.things(work?.done ?: 0)} done."
    }
}

/** The seven days on the Today page, with the count next to them. */
@Composable
fun WeekChain(shell: Shell, part: Float, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val chain = shell.history.chain
    val today = shell.today
    Row(
        modifier.press("Your streak, ${inARow(chain.now)}") { shell.nav.go(Route.Streak) }.fillMaxWidth().heightIn(min = 52.dp).padding(top = 12.dp, bottom = 2.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        LinkRow(chain.week(today), 20.dp, slab = true, letters = weekLetters(today), part = part)
        Column(Modifier.weight(1f).padding(start = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Txt("${chain.now}", type(21, 560, 1.1f, figures = true), color = look.slabInk, lines = 1)
            Small("in a row", size = 13, color = look.slabInk2, lines = 1)
        }
    }
}
