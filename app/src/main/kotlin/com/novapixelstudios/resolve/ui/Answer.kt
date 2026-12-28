package com.novapixelstudios.resolve.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.data.Store
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Chip
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Label
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.SlideBar
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.Tag
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.guide.FirstTime
import com.novapixelstudios.resolve.guide.Guide
import com.novapixelstudios.resolve.guide.spot
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Reason
import com.novapixelstudios.resolve.planner.Rules
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.State
import com.novapixelstudios.resolve.route
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.time.LocalDate

enum class Pick { DONE, MOVE, DROP }

/** One card, three answers. For one item, or for everything a day left open. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnswerPage(id: Long?, date: LocalDate?) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val today = shell.today
    val items by remember(id, date) {
        if (id != null) shell.store.item(id).let { f -> kotlinx.coroutines.flow.flow { f.collect { emit(listOfNotNull(it)) } } } else shell.store.items(date ?: today)
    }.live(null)
    val open = items?.filter { !it.state.answered }?.sortedWith(compareBy({ it.start ?: java.time.LocalTime.MAX }, { it.id })) ?: return
    val item = open.firstOrNull()

    // Nothing to answer here any more: it was done from a notification, or this was the last one.
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(item == null) { if (item == null && !busy) shell.afterAnswers(items?.firstOrNull()?.day ?: date ?: today) }
    if (item == null) return

    val shrink = Rules.mustShrink(item)
    var pick by remember(item.id) { mutableStateOf(if (shrink) null else Pick.MOVE) }
    val next = remember(item.id) { nextDays(maxOf(today, item.day), shell) }
    var to by remember(item.id) { mutableStateOf(next.first()) }
    var why by remember(item.id) { mutableStateOf<Reason?>(null) }
    var minutes by remember(item.id) { mutableIntStateOf(if (shrink) Store.halved(item.minutes) else item.minutes) }
    var calendar by remember { mutableStateOf(false) }
    val far = to !in next

    fun answer() {
        val p = pick ?: return
        busy = true
        shell.act {
            when (p) {
                Pick.DONE -> { shell.store.done(item.id); shell.sound.play(if (item.must) Sound.DONE_MUST else Sound.DONE) }
                Pick.MOVE -> { shell.store.move(item.id, to, why ?: Reason.OUT_OF_TIME, if (shrink) minutes else null); shell.sound.play(Sound.MOVED) }
                Pick.DROP -> { shell.store.drop(item.id, why ?: Reason.NOT_NEEDED); shell.sound.play(Sound.DROPPED) }
            }
            if (id != null) {
                shell.nav.start(Route.Today)
                if (p == Pick.DONE && item.must) shell.nav.go(Route.ProofOf(item.id)) else {
                    shell.say(if (p == Pick.MOVE) "Moved to ${Say.near(to, today)}" else if (p == Pick.DROP) "Dropped" else "Done", "Undo") { shell.undo(item) }
                    shell.resolvedIfOver(item.day)
                }
            } else if (open.size == 1) {
                delay(420)
                shell.afterAnswers(item.day)
            }
            busy = false
        }
    }

    Page(gap = 16.dp, foot = {
        Pill(
            when (pick) {
                Pick.DONE -> "Mark it done"
                Pick.MOVE -> if (shrink) "Shrink to ${Say.minutes(minutes)} and move" else "Move to ${Say.near(to, today)}"
                Pick.DROP -> "Drop it"
                null -> "Choose an answer"
            },
            Modifier.fillMaxWidth(), enabled = pick != null, onClick = ::answer,
        )
    }) {
        BackBar(if (id == null) Say.time(shell.settings.hours.close).takeIf { item.day == today } ?: Say.weekday(item.day) else item.start?.let(Say::time) ?: "", onBack = { shell.nav.back() })
        if (id != null) Headline(if (shrink) "Moved three times." else "What happens", if (shrink) "Shrink it or drop it?" else "with this one?")
        else Headline("${Say.count(open.size)} left", if (item.day == today) "to answer" else "from ${Say.weekday(item.day)}")

        Box(Modifier.padding(top = if (open.size > 1) 10.dp else 0.dp)) {
            if (open.size > 1) Box(Modifier.offset(y = (-10).dp).padding(horizontal = 24.dp).fillMaxWidth().height(40.dp).clip(RoundedCornerShape(18.dp)).background(look.card2.copy(alpha = look.card2.alpha * .7f)))
            AnimatedContent(item, transitionSpec = {
                (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 2 } + fadeOut())
            }, contentKey = { it.id }, label = "card") { one -> ItemCard(shell, one) }
        }
        Row(Modifier.spot("answers").fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Big(Icons.Check, "Done", look.limeWash, look.limeInk, pick, Pick.DONE) { shell.sound.tick(); pick = it }
            Big(if (shrink) Icons.Sliders else Icons.ArrowRight, if (shrink) "Shrink" else "Move", look.violetWash, look.violetInk, pick, Pick.MOVE) { shell.sound.tick(); pick = it }
            Big(Icons.Close, "Drop", look.card2, look.ink, pick, Pick.DROP) { shell.sound.tick(); pick = it }
        }
        AnimatedVisibility(pick == Pick.MOVE || pick == Pick.DROP, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (pick == Pick.MOVE) {
                    if (shrink) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Label("Make it smaller"); Small("${Say.minutes(minutes)}, was ${Say.minutes(item.minutes)}", figures = true, size = 15) }
                        SlideBar(minutes, 5..(item.minutes - 5).coerceAtLeast(10) step 5, "New length", say = Say::minutes) { minutes = it; shell.sound.tick(.6f) }
                    }
                    Label("Move it to")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        next.forEach { day -> Chip(Say.shortDay(day), day == to) { shell.sound.tick(); to = day } }
                        Chip(if (far) Say.shortDate(to) else "Pick a day", far) { shell.sound.play(Sound.TAP); calendar = true }
                    }
                }
                Label("Why?", Modifier.padding(top = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val reasons = listOf(Reason.OUT_OF_TIME, Reason.TOO_TIRED, Reason.BLOCKED, Reason.TOO_BIG, Reason.FORGOT) + if (pick == Pick.DROP) listOf(Reason.NOT_NEEDED) else emptyList()
                    reasons.forEach { r -> Chip(Say.reason(r), r == why) { shell.sound.tick(); why = if (why == r) null else r } }
                }
            }
        }
    }
    if (calendar) DateSheet("Move it to", to, maxOf(today, item.day).plusDays(1), onClose = { calendar = false }) { to = it; calendar = false }
    FirstTime("answer", Guide.Answering)
}

@Composable
private fun ItemCard(shell: Shell, item: Item) {
    val look = LocalLook.current
    val solid = if (look.dark) Color(0xFF1C1A1F) else look.card
    Card(radius = 30.dp, padding = androidx.compose.foundation.layout.PaddingValues(20.dp), gap = 22.dp, color = solid) {
        Row(Modifier.fillMaxWidth().heightIn(min = 26.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Small(listOfNotNull(item.start?.let(Say::time), Say.minutes(item.minutes)).joinToString(", "), figures = true)
            if (item.must) Tag("Must", look.emberWash, look.emberInk)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Txt(item.title, type(26, 550, 1.1f, -.015f))
            val times = when (item.moves) { 0 -> null; 1 -> "Moved once before."; 2 -> "Moved twice before."; else -> "Moved ${item.moves} times before." }
            val goal = shell.aimOf(item)?.goal?.title?.let { "$it." }
            val state = if (item.state == State.RUNNING) "Still running." else null
            listOfNotNull(goal, state, times).takeIf { it.isNotEmpty() }?.let { Small(it.joinToString(" "), size = 15) }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Big(icon: ImageVector, text: String, wash: Color, ink: Color, chosen: Pick?, me: Pick, onPick: (Pick) -> Unit) {
    val on = chosen == me
    val strength by animateFloatAsState(if (chosen == null || on) 1f else .42f, label = "answer")
    Column(
        Modifier.weight(1f).press(role = Role.RadioButton, state = if (on) "Chosen" else null) { onPick(me) }.graphicsLayer { alpha = strength }.heightIn(min = 92.dp).clip(RoundedCornerShape(28.dp)).background(wash).padding(vertical = 12.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Icon(icon, size = 24.dp, color = ink)
        Txt(text, Type.label, color = ink)
    }
}

/** The next two days that are not rest days. */
private fun nextDays(after: LocalDate, shell: Shell): List<LocalDate> =
    generateSequence(after.plusDays(1)) { it.plusDays(1) }.take(14).filter { !shell.settings.hours.restsOn(it) }.take(2).toList().ifEmpty { listOf(after.plusDays(1), after.plusDays(2)) }

/** After the last answer: today has its moment, an older day goes quietly. */
suspend fun Shell.afterAnswers(day: LocalDate) {
    val over = store.day(day).first().closed
    if (over && day == today) { nav.start(Route.Today); nav.go(Route.Resolved(day.route)) } else nav.start(Route.Today)
}
