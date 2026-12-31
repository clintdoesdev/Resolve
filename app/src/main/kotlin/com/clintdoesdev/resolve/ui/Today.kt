package com.clintdoesdev.resolve.ui

import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.clintdoesdev.resolve.Route
import com.clintdoesdev.resolve.design.Bead
import com.clintdoesdev.resolve.design.Divider
import com.clintdoesdev.resolve.design.Dot
import com.clintdoesdev.resolve.design.Fit
import com.clintdoesdev.resolve.design.Gauge
import com.clintdoesdev.resolve.design.GlassOnEmber
import com.clintdoesdev.resolve.design.Headline
import com.clintdoesdev.resolve.design.Icon
import com.clintdoesdev.resolve.design.Icons
import com.clintdoesdev.resolve.design.ItemRow
import com.clintdoesdev.resolve.design.LinkRow
import com.clintdoesdev.resolve.design.LocalLook
import com.clintdoesdev.resolve.design.Look
import com.clintdoesdev.resolve.design.RoundButton
import com.clintdoesdev.resolve.design.Section
import com.clintdoesdev.resolve.design.Small
import com.clintdoesdev.resolve.design.Sound
import com.clintdoesdev.resolve.design.StateDot
import com.clintdoesdev.resolve.design.Txt
import com.clintdoesdev.resolve.design.Type
import com.clintdoesdev.resolve.design.press
import com.clintdoesdev.resolve.design.surface
import com.clintdoesdev.resolve.design.type
import com.clintdoesdev.resolve.guide.FirstTime
import com.clintdoesdev.resolve.guide.Guide
import com.clintdoesdev.resolve.guide.spot
import com.clintdoesdev.resolve.planner.Item
import com.clintdoesdev.resolve.planner.Ladder
import com.clintdoesdev.resolve.planner.ProofKind
import com.clintdoesdev.resolve.planner.Record
import com.clintdoesdev.resolve.planner.Say
import com.clintdoesdev.resolve.planner.State
import com.clintdoesdev.resolve.route
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** What is still open today: what is on now, how far the day is, then what is next. */
@Composable
fun TodayPage() {
    val shell = LocalShell.current
    val today = shell.today
    val store = shell.store
    val day by remember(today) { store.day(today) }.live(null)
    val items by remember(today) { store.items(today) }.live(null)
    val before by remember(today) { store.leftOpen(today) }.live(emptyList())
    val proofs by remember { store.proofs() }.live(emptyMap())
    val moved by remember(today) { store.movedTo(today) }.live(emptyMap())
    val settings by shell.graph.settings.flow.live(shell.settings)

    Page(tabs = true, gap = 18.dp) {
        Head(shell, settings.name)
        val d = day ?: return@Page
        val list = items ?: return@Page
        val open = list.filter { !it.state.answered }
        val rest = settings.hours.restsOn(today, d)
        val close = Say.time(settings.hours.close)

        when {
            d.signed && open.isNotEmpty() -> Headline("${Say.things(open.size)} left", if (settings.hours.close < settings.hours.wake || shell.now.toLocalTime() < settings.hours.close) "before $close" else "to answer")
            d.signed -> Headline("Nothing left", "for today")
            rest && list.isEmpty() -> Headline("Rest day.", "Nothing has to happen.")
            list.isEmpty() -> Headline("Nothing signed", "yet today")
            else -> Headline(Say.things(open.size), if (open.size == 1) "waits for you today" else "wait for you today")
        }

        LeftBehind(shell, before)
        val on = open.firstOrNull { it.state == State.RUNNING && !it.paused } ?: open.firstOrNull { it.state == State.RUNNING } ?: nextUp(open, shell.now.toLocalTime())
        when {
            !d.signed && !(rest && list.isEmpty()) -> SignCard(shell, today)
            on != null -> NowCard(shell, on)
        }
        YearTurns(shell)
        BigDayNear(shell)
        // In the last three days of a quarter it is time to close it.
        val closing = shell.aims.filter { closes(it, today) && today >= it.target.end.minusDays(2) }
        if (closing.isNotEmpty() && before.isEmpty() && yearToSign(today) == null) CloseRow(closing)
        if (d.signed) Progress(shell, list)
        FirstTime("ring", Guide.Ring, ready = d.signed && Guide.TOUR in settings.seen)
        FirstTime("call", Guide.Calling, ready = d.signed && on?.state == State.OPEN && on.start?.let { it <= shell.now.toLocalTime() } == true)

        val next = open.filter { it !== on || !d.signed }
        val answered = list.filter { it.state.answered }
        if (next.isNotEmpty() || (d.signed && open.isNotEmpty())) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Section(if (d.signed) "Next" else "Planned so far", Modifier.padding(horizontal = 2.dp))
                if (d.signed && open.size > 1) Small("Rough day?", Modifier.press { shell.nav.go(Route.Rough) }.spill(9.dp).padding(vertical = 14.dp, horizontal = 4.dp))
            }
            next.forEach { item -> OpenRow(shell, item) }
            if (d.signed && open.isNotEmpty()) ItemRow(close, "Close the day", "One answer for each open item", end = { StateDot(Dot.OPEN) }) {
                shell.nav.go(Route.Answer(day = today.route))
            }
        }
        if (answered.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Section(if (open.isEmpty()) "How it went" else "Earlier", Modifier.padding(horizontal = 2.dp, vertical = 5.dp))
            answered.sortedBy { it.start ?: java.time.LocalTime.MAX }.forEach { item ->
                ItemRow(item.start?.let(Say::time) ?: "–", item.title, outcome(item, proofs[item.id], moved[item.id], today), end = { StateDot(item.state.dot) }) {
                    if (item.state == State.DONE) shell.nav.go(Route.ProofOf(item.id)) else shell.say("${item.title}: ${outcome(item, null, moved[item.id], today).lowercase()}", "Undo") { shell.undo(item) }
                }
            }
            if (open.isEmpty() && d.signed) Record.score(list)?.let { Small("$it% of what you signed got done.", Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) }
        }
    }
}

@Composable
private fun Head(shell: Shell, name: String) {
    val look = LocalLook.current
    val problems = remember(shell.now) { shell.graph.health.checks(shell.settings.autoStart).count { !it.ok } }
    val narrow = shell.glass.width < 380
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(if (narrow) 8.dp else 12.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Row(
            Modifier.spot("you").press("Settings") { shell.nav.go(Route.Settings) },
            Arrangement.spacedBy(if (narrow) 9.dp else 12.dp), Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(look.card2), Alignment.Center) {
                if (name.isBlank()) Icon(Icons.User, size = 21.dp) else Txt(name.trim().first().uppercase(), type(17, 560))
            }
            // Large or bold text needs the short date as well, and a greeting that gets a little smaller before it is cut.
            Column(Modifier.weight(1f, fill = false)) {
                Small(if (narrow || LocalDensity.current.fontScale > 1.05f || boldText()) Say.shortDay(shell.today) + " " + Say.month(shell.today.month) else Say.longDate(shell.today), lines = 1)
                Fit(greeting(shell.now), Type.title)
            }
        } }
        val run = shell.history
        // The chain takes the place of the theme button once there is one. The theme is in Settings too.
        if (run.first != null) Row(
            Modifier.spot("streak").press("Your streak, ${inARow(run.chain.now)}") { shell.nav.go(Route.Streak) }.heightIn(min = 48.dp).surface(CircleShape).padding(start = 13.dp, end = 14.dp),
            Arrangement.spacedBy(if (narrow) 5.dp else 8.dp), Alignment.CenterVertically,
        ) {
            // On a narrow phone the number is enough, so the date next to it stays whole.
            if (LocalDensity.current.fontScale < 1.3f && !narrow) LinkRow(listOf(Bead.DONE, Bead.DONE), 9.5.dp) else Icon(Icons.LinkIcon, size = 15.dp, color = look.limeInk)
            Txt("${run.chain.now}", type(16, 560, figures = true), lines = 1)
        }
        // With large text the words need the room.
        else if (LocalDensity.current.fontScale < 1.3f) RoundButton(if (look.dark) Icons.Sun else Icons.Moon, if (look.dark) "Light theme" else "Dark theme") {
            shell.tick()
            shell.graph.settings.update { it.copy(theme = if (look.dark) com.clintdoesdev.resolve.data.Theme.LIGHT else com.clintdoesdev.resolve.data.Theme.DARK) }
        }
        Box(Modifier.spot("bell")) {
            RoundButton(Icons.Bell, if (problems == 0) "Alarm check" else "Alarm check, $problems to fix") { shell.nav.go(Route.AlarmCheck()) }
            if (problems > 0) Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(11.dp).clip(CircleShape).background(look.ember))
        }
    }
}

/** True when the phone is set to bold text, which makes every word wider. */
@Composable
private fun boldText(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && LocalConfiguration.current.fontWeightAdjustment.let { it > 0 && it != Configuration.FONT_WEIGHT_ADJUSTMENT_UNDEFINED }

/** Things from days that are over and never got an answer. */
@Composable
private fun LeftBehind(shell: Shell, items: List<Item>) {
    val date = items.minOfOrNull { it.day } ?: return
    AskRow("${Say.things(items.count { it.day == date })} left from ${ago(date, shell.today)}", "Give each one an answer first") { shell.nav.go(Route.Answer(day = date.route)) }
}

@Composable
private fun EmberBox(modifier: Modifier = Modifier, glass: Float, onClick: () -> Unit, where: (Rect) -> Unit = {}, content: @Composable () -> Unit) = Box(
    modifier.fillMaxWidth().press(scale = .985f, onClick = onClick).clip(RoundedCornerShape(32.dp)).background(LocalLook.current.accent.cardBrush),
) {
    GlassOnEmber(glass, Modifier.align(Alignment.TopEnd).offset(x = 26.dp, y = (-30).dp).size(196.dp).onGloballyPositioned { where(it.boundsInRoot()) })
    Box(Modifier.padding(start = 20.dp, end = 18.dp, top = 20.dp, bottom = 14.dp)) { content() }
}

/** The ember card has two answers in one bar. The dark one is the bigger step. */
@Composable
private fun TwoButtons(left: Pair<ImageVector, String>, right: Pair<ImageVector, String>, onLeft: () -> Unit, onRight: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = .96f)).padding(5.dp), Arrangement.spacedBy(4.dp),
) {
    for ((i, side) in listOf(left to onLeft, right to onRight).withIndex()) {
        val (button, click) = side
        val ink = if (i == 0) Look.Light.ink else Color.White
        Row(
            Modifier.weight(1f).press(onClick = click).heightIn(min = 48.dp).clip(CircleShape).background(if (i == 0) Color.Transparent else Look.Light.ink),
            Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            Icon(button.first, size = 18.dp, color = ink)
            Txt(button.second, type(16, 530), color = ink, lines = 1)
        }
    }
}

@Composable
private fun NowCard(shell: Shell, item: Item) {
    val running = item.state == State.RUNNING
    val ms = shell.graph.now.msAt(shell.now)
    val density = LocalDensity.current.density
    var place by remember { mutableStateOf(Rect.Zero) }
    val late = Ladder.lateBy(item, shell.now)
    val top = when {
        running -> timerSaid(item, ms)
        item.callAt != null -> "Rings again at ${Say.time(item.callAt!!.toLocalTime())}"
        item.start == null -> listOfNotNull("Any time", Say.length(item.minutes)).joinToString(", ")
        late >= 1 -> "${Say.minutes(late.toInt())} late"
        else -> "Next, ${Say.time(item.start!!)}"
    }
    val go = {
        shell.tick()
        if (place != Rect.Zero) shell.from = Triple(place.center.x / density, place.center.y / density, place.width / density * .43f)
        shell.act { if (item.state != State.RUNNING || item.paused) shell.store.start(item.id); shell.nav.go(Route.Focus(item.id)) }
        Unit
    }
    var asks by remember(item.id) { mutableStateOf(false) }
    var menu by remember(item.id) { mutableStateOf(false) }
    // Only the button starts it. A touch anywhere else on the card shows what can be done.
    EmberBox(Modifier.spot("now"), if (!running) 1f else if (item.endless) part(item, ms) else item.leftMs(ms).toFloat() / item.plannedMs, { if (running) go() else menu = true }, { place = it }) {
        Column(verticalArrangement = Arrangement.spacedBy(30.dp)) {
            Column(Modifier.fillMaxWidth(.56f).heightIn(min = 76.dp), Arrangement.spacedBy(5.dp)) {
                Txt(top, type(15, 560), color = Color.White, lines = 1)
                Txt(item.title, type(25, 560, 1.08f, -.015f), color = Color.White, lines = 3)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TwoButtons((if (running) Icons.Hourglass else Icons.Play) to (if (running) "Focus" else "Start"), Icons.Check to "Done", { if (item.early(shell.now)) asks = true else go() }) { shell.finish(item) }
                if (shell.offersTwo(item)) Txt(
                    "Moved ${times(item.moves)}. Just do two minutes", type(15, 540), Modifier.press { shell.tick(); shell.nav.go(Route.Two(item.id)) }.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 14.dp), Color.White, align = TextAlign.Center, lines = 2,
                )
            }
        }
    }
    if (asks) EarlySheet(item, { asks = false }, go)
    if (menu) ItemSheet(item) { menu = false }
}

@Composable
private fun SignCard(shell: Shell, today: LocalDate) {
    val go = { shell.nav.go(Route.Sign(today.route)) }
    EmberBox(Modifier.spot("now"), .08f, go) {
        Column(verticalArrangement = Arrangement.spacedBy(30.dp)) {
            Column(Modifier.fillMaxWidth(.56f).heightIn(min = 76.dp), Arrangement.spacedBy(5.dp)) {
                Txt("Takes a minute", type(15, 560), color = Color.White)
                Txt("Sign the day", type(25, 560, 1.08f, -.015f), color = Color.White)
            }
            TwoButtons(Icons.Sliders to "Pick", Icons.ArrowRight to "Sign", { shell.nav.go(Route.Pick(today.route)) }, go)
        }
    }
}

/** The day as one ring, and what it is made of. */
@Composable
private fun Progress(shell: Shell, items: List<Item>) {
    val look = LocalLook.current
    val answered = items.count { it.state.answered }
    val done = items.count { it.state == State.DONE }
    val gone = answered - done
    val dropped = items.any { it.state == State.DROPPED }
    Column(Modifier.fillMaxWidth().surface(RoundedCornerShape(30.dp), look.slab).padding(start = 18.dp, end = 14.dp, top = 16.dp, bottom = 10.dp)) { Row(
        Modifier.spot("ring").fillMaxWidth()
            .clearAndSetSemantics { contentDescription = "$answered of ${items.size} answered. $done done, $gone ${if (dropped) "moved or dropped" else "moved"}, ${items.size - answered} left." },
        Arrangement.spacedBy(20.dp), Alignment.CenterVertically,
    ) {
        Gauge(78.dp, if (items.isEmpty()) 0f else answered.toFloat() / items.size, 7.dp, Look.Dark.lime, track = look.slabLine) {
            Txt("$answered/${items.size}", type(19, 560, 1.1f, figures = true), color = look.slabInk)
        }
        Row(Modifier.weight(1f).heightIn(min = 52.dp).height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            for ((i, stat) in listOf(done to "Done", gone to (if (dropped) "Let go" else "Moved"), items.size - answered to "Left").withIndex()) {
                if (i > 0) Divider(Modifier.width(1.dp).fillMaxHeight(), look.slabLine)
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                    Txt("${stat.first}", type(23, 560, 1.1f, figures = true), color = look.slabInk)
                    Small(stat.second, color = look.slabInk2, lines = 1)
                }
            }
        }
    }
        Divider(Modifier.padding(top = 14.dp).fillMaxWidth().height(1.dp), look.slabLine)
        WeekChain(shell, partOf(items))
    }
}

/** What the end of a year, and the first days of the next, have to offer. */
@Composable
private fun YearTurns(shell: Shell) {
    val today = shell.today
    val year = yearToSign(today) ?: return
    val note by remember(year) { shell.store.year(year) }.live(null)
    val n = note ?: return
    if (today.monthValue == 12 && today.dayOfMonth == 31) {
        val left = java.time.Duration.between(shell.now, today.plusDays(1).atStartOfDay()).seconds
        GoRow(Icons.Moon, "The last day of ${today.year}", hoursLeft(left).replaceFirstChar { it.uppercase() } + ". Look back, and choose what is next") { shell.nav.go(Route.Eve) }
    } else if (today.monthValue == 1 && today.dayOfMonth <= 10 && !n.signed) GoRow(Icons.Target, "Choose what $year is for", "Three goals at most, signed once") { shell.nav.go(Route.YearGoals(year)) }
}

/** The next big day, when it is close, or when there is still work before it that has no place yet. */
@Composable
private fun BigDayNear(shell: Shell) {
    val today = shell.today
    val days by remember { shell.store.bigDays() }.live(emptyList())
    val prep by remember { shell.store.prep() }.live(emptyMap())
    val next = days.filter { it.date >= today }.minByOrNull { it.date } ?: return
    val left = next.daysTo(today)
    val missing = next.blocks - prep[next.id].orEmpty().count { it.state == State.DONE || !it.state.answered }
    if (left > 1 && (left > 14 || missing <= 0)) return
    GoRow(Icons.Flag, next.title, nearSaid(left) + if (missing > 0 && left > 1) ". ${Say.things(missing, "block")} of work ${if (missing == 1) "has" else "have"} no day yet" else "") { shell.nav.go(Route.BigDays(next.id)) }
}

@Composable
private fun OpenRow(shell: Shell, item: Item) {
    var menu by remember(item.id) { mutableStateOf(false) }
    val late = Ladder.lateBy(item, shell.now)
    val sub = listOf(shell.under(item), if (item.paused) "paused" else if (late >= 1) "late" else "").filter { it.isNotEmpty() }.joinToString(", ").replaceFirstChar { it.uppercase() }
    ItemRow(item.start?.let(Say::time) ?: "–", item.title, sub, end = { StateDot(Dot.OPEN) }) { menu = true }
    if (menu) ItemSheet(item) { menu = false }
}

// ---- what the buttons do, shared by every page that has them

/** Done. A must then goes to its proof, everything else can be taken back for a few seconds. */
fun Shell.finish(item: Item, after: () -> Unit = {}) = act {
    val must = item.must
    store.done(item.id)
    sound.play(Sound.DONE)
    val proof = must || (stepOf(item)?.proof ?: ProofKind.NONE) != ProofKind.NONE
    after()
    delay(260)
    if (proof) nav.go(Route.ProofOf(item.id)) else { say("${item.title}: done", "Undo") { undo(item) }; resolvedIfOver(item.day) }
}

fun Shell.undo(item: Item) { act { store.undo(item.id); tick() } }

/** When the last open thing of today has its answer, the day has its moment. */
suspend fun Shell.resolvedIfOver(date: LocalDate) {
    if (date != today || !store.day(date).first().closed) return
    delay(500)
    // Half a second is enough for an undo.
    if (store.day(date).first().closed) nav.go(Route.Resolved(date.route))
}

