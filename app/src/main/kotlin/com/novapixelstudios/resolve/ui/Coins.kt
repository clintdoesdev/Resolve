package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.design.Bowl
import com.novapixelstudios.resolve.design.BowlLayer
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Chip
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Label
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.Part
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Sheet
import com.novapixelstudios.resolve.design.SlideBar
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Jar
import com.novapixelstudios.resolve.planner.Say
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.delay

/** The most coins that are drawn. The number above them is always the real one. */
private const val COINS = 18

/** "₦1,000". */
fun Jar.price(n: Int = each) = currency + NumberFormat.getIntegerInstance(Locale.UK).format(n)

/** The money sign of the phone, when it is one the jar knows. */
private fun currencyHere(): String = try { Currency.getInstance(Locale.getDefault()).getSymbol(Locale.getDefault()).takeIf { it in Jar.Currencies } } catch (_: IllegalArgumentException) { null } ?: "₦"

/** What missed musts have cost so far. The app only counts, and the money is paid by hand. */
@Composable
fun JarPage() {
    val shell = LocalShell.current
    val calm = LocalCalm.current
    val today = shell.today
    val settings by shell.graph.settings.flow.live(shell.settings)
    val jar = settings.jar
    val since = jar.since ?: Long.MAX_VALUE
    val items by remember(today) { shell.store.items(today.minusDays(400), today) }.live(emptyList())
    val missed = remember(items, since, jar.on) { if (jar.on) Jar.missed(items, since).sortedBy { it.answeredAt } else emptyList() }
    var sheet by remember { mutableStateOf<String?>(null) }
    val bowl = remember { Bowl(calm) { hard -> if (hard > .35f) shell.haptics.play(Feeling.TICK) } }
    fun change(to: (Jar) -> Jar) = shell.graph.settings.update { it.copy(jar = to(it.jar)) }

    Hero(
        bar = { BackBar("The jar") { if (jar.on) RoundButton(Icons.Sliders, "Change the jar", iconSize = 20.dp) { sheet = "jar" } } },
        gap = 16.dp,
        foot = {
            if (!jar.on) Caption("Put a price on it", "A missed must costs you money. You choose how much, and who gets it.", size = 30)
            else Caption(if (missed.isEmpty()) "The jar is empty" else "${jar.say(missed.size)} in the jar", saidOf(missed, jar), size = 30)
            Price(jar, ::change) { shell.haptics.play(Feeling.TICK) }
            if (!jar.on) BoxedLine(jar.to, "Who gets it, for example my brother", label = "Who gets it") { to -> change { it.copy(to = to) } }
            if (!jar.on) Currencies(jar, ::change) { shell.tick() }
        },
        button = {
            if (!jar.on) Pill("Start the jar", Modifier.fillMaxWidth()) { shell.tick(); change { it.copy(on = true, since = shell.graph.now.ms(), to = it.to.trim()) } }
            else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                SoftPill("What is in it", Modifier.weight(1f), height = 58.dp, enabled = missed.isNotEmpty()) { sheet = "missed" }
                Pill("I paid it", Modifier.weight(1f), enabled = missed.isNotEmpty()) {
                    val before = jar.since
                    change { it.copy(since = shell.graph.now.ms()) }
                    shell.haptics.play(Feeling.LAND)
                    shell.say("Paid ${jar.say(missed.size)}", "Undo") { change { it.copy(since = before) } }
                }
            }
            Small("RESOLVE only counts. You pay it yourself.", size = 14, align = TextAlign.Center)
        },
        onTop = { BowlLayer(bowl, icons = emptyList()) },
    ) { room ->
        val r = min(min(room.width, 480f) * .34f, room.height * .44f)
        LaunchedEffect(room) { shell.glass.come(room.y, r, glow = 0f, aura = .2f, haze = .26f, x = room.x); bowl.place(room.x, room.y, r) }
        var had by remember { mutableStateOf<List<Item>?>(null) }
        LaunchedEffect(missed, room) {
            val last = had
            had = missed
            if (missed.isEmpty() && !last.isNullOrEmpty()) {
                // Paid: the coins fly out, and the glass closes in lime for a moment.
                bowl.emptyOut()
                shell.glass.come(room.y, r, Light.LIME, glow = .8f, aura = .6f, haze = .26f, x = room.x, sweep = true)
                delay(2200)
                shell.glass.ease(Part.GLOW, 0f, 3f)
                return@LaunchedEffect
            }
            val shown = missed.takeLast(COINS)
            val size = .235f * min(1f, sqrt(8f / shown.size.coerceAtLeast(1)))
            if (!calm && shown.isNotEmpty() && shown.none { bowl.has(it.id) }) delay(450)
            for (item in shown) if (!bowl.has(item.id)) { bowl.drop(item.id, 0, size, Bowl.COIN); if (!calm) delay(190) }
        }
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    bowl.finger = Offset(down.position.x / density, down.position.y / density)
                    drag(down.id) { bowl.finger = Offset(it.position.x / density, it.position.y / density); it.consume() }
                    bowl.finger = null
                }
            },
        )
    }
    when (sheet) {
        "missed" -> Sheet({ sheet = null }, "Missed musts") {
            missed.asReversed().take(30).forEach { item ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Txt(item.title, Type.title, lines = 2); Small("${Say.shortDay(item.day)} ${Say.shortDate(item.day).substringAfter(' ')}${item.reason?.let { ", ${Say.reason(it).lowercase()}" }.orEmpty()}") }
                    Txt(jar.price(), Type.title)
                }
            }
        }
        "jar" -> Sheet({ sheet = null }, "The jar") {
            Label("Who gets it")
            BoxedLine(jar.to, "My brother", label = "Who gets it") { to -> change { it.copy(to = to) } }
            Label("Money")
            Currencies(jar, ::change) { shell.tick() }
            SoftPill("Stop the jar", Modifier.fillMaxWidth()) { sheet = null; shell.tick(); change { it.copy(on = false, since = null) } }
        }
    }
}

private fun saidOf(missed: List<Item>, jar: Jar): String = when {
    missed.isEmpty() -> "It fills when a must is moved or dropped."
    else -> (if (missed.size == 1) "One missed must." else "${Say.count(missed.size)} missed musts.") + if (jar.to.isBlank()) "" else " It goes to ${yours(jar.to)}."
}

/** "My brother" is what its owner types, and "your brother" is what the app says. */
private fun yours(to: String): String = to.trim().let { if (it.startsWith("my ", ignoreCase = true)) "your " + it.drop(3) else it }

@Composable
private fun Price(jar: Jar, change: ((Jar) -> Jar) -> Unit, onTick: () -> Unit) {
    val prices = remember(jar.currency) { Jar.prices(jar.currency) }
    Card(radius = 28.dp, padding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Txt("A missed must costs", Type.title, Modifier.weight(1f).padding(end = 10.dp))
            Txt(jar.price(), Type.title.copy(fontFeatureSettings = "tnum"), lines = 1)
        }
        val at = prices.indexOf(jar.each).takeIf { it >= 0 } ?: prices.indexOfLast { it <= jar.each }.coerceAtLeast(0)
        SlideBar(at, 0..prices.lastIndex step 1, "What a missed must costs", say = { jar.price(prices[it]) }) { i -> onTick(); change { it.copy(each = prices[i]) } }
    }
}

@Composable
private fun Currencies(jar: Jar, change: ((Jar) -> Jar) -> Unit, onTick: () -> Unit) {
    LaunchedEffect(Unit) { if (!jar.on && jar.since == null && jar.currency == "₦") currencyHere().let { sign -> if (sign != jar.currency) change { it.copy(currency = sign, each = Jar.prices(sign)[2]) } } }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        for (sign in Jar.Currencies) Chip(sign, sign == jar.currency) {
            onTick()
            // The place on the slider stays, because the number would make no sense in other money.
            val place = Jar.prices(jar.currency).indexOf(jar.each).coerceAtLeast(0)
            change { it.copy(currency = sign, each = Jar.prices(sign)[place]) }
        }
    }
}
