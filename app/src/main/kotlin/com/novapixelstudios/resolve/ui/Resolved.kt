package com.novapixelstudios.resolve.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Bead
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.LinkRow
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.rememberRingArt
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.design.weave
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.LinkKind
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.State
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The ring closes, and lands with the chord. */
@Composable
fun ResolvedPage(date: LocalDate) {
    val shell = LocalShell.current
    val calm = LocalCalm.current
    val items by remember(date) { shell.store.items(date) }.live(emptyList())
    val lines = remember { List(3) { Animatable(0f) } }
    val chain = shell.history.chain
    // Only today has a chain that has just grown.
    val run = chain.now.takeIf { date == shell.today && chain.on(date)?.kind == LinkKind.DONE }
    val rail = remember(chain) { Rail(chain.links, date, ahead = 0) }
    val art = rememberRingArt()
    val slide = remember { Animatable(0f) }

    LaunchedEffect(date) {
        val glass = shell.glass
        glass.riseTo(glass.height * .36f, minOf(glass.width * .33f, glass.height * .17f), Light.LIME)
        shell.sound.play(Sound.DAY_RESOLVED)
        glass.closeRing(Sound.DAY_RESOLVED.lands)
        listOf(1700L, 2000L, 2300L).forEachIndexed { i, wait ->
            launch { delay(if (calm) 0 else wait); lines[i].animateTo(1f, tween(if (calm) 1 else 800)) }
        }
        delay(if (calm) 1 else Sound.DAY_RESOLVED.lands.toLong())
        glass.flare()
        shell.haptics.play(Feeling.LAND)
        delay(if (calm) 1 else 700)
        slide.animateTo(1f, tween(if (calm) 1 else 900))
        if (!calm) glass.shake(.045f)
        shell.haptics.play(Feeling.TICK)
    }
    if (run != null) Box(
        Modifier.fillMaxSize().fadeSides().drawBehind {
            val k = slide.value
            if (k <= 0f) return@drawBehind
            val glass = shell.glass
            val r = minOf(glass.width * .33f, glass.height * .17f)
            weave(art, hoops(rail.last.toFloat(), rail, glass.width / 2, glass.height * .36f, r * .835f, (glass.width * .078f).coerceIn(24f, 33f), glass.width, 1f).map { it.copy(x = it.x - glass.width * .55f * (1 - soft(k)), alpha = it.alpha * k) })
        },
    )
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), Alignment.TopCenter) {
        Small(Say.longDate(date), Modifier.padding(top = 28.dp))
        Column(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 26.dp + bottomInset()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            fun come(i: Int) = Modifier.graphicsLayer { alpha = lines[i].value; translationY = (1 - lines[i].value) * 8.dp.toPx() }
            Txt("Resolved", type(46, 540, 1.1f, -.03f), come(0))
            Small(said(items), come(1).padding(top = 12.dp), size = 18, align = TextAlign.Center)
            if (run != null) Row(Modifier.graphicsLayer { alpha = slide.value }.padding(top = 14.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                LinkRow(listOf(Bead.DONE, Bead.DONE), 9.5.dp)
                Txt(inARow(run), type(18, 540, figures = true))
            }
            Spacer(Modifier.height(if (run in MILES) 22.dp else 34.dp))
            if (run != null && run in MILES) SoftPill("See your $run days as a circle", Modifier.graphicsLayer { alpha = slide.value }.fillMaxWidth().padding(bottom = 10.dp), height = 56.dp) { shell.nav.go(Route.Milestones(run)) }
            val next = date.plusDays(1)
            Pill("See ${Say.weekday(next)}", come(2).fillMaxWidth()) {
                shell.calendarDay = next
                shell.nav.start(Route.Calendar)
            }
        }
    }
}

/** "Four done, two moved. Nothing left open." No cheering, just what happened. */
fun said(items: List<Item>): String {
    val parts = listOf(State.DONE to "done", State.MOVED to "moved", State.DROPPED to "dropped")
        .mapNotNull { (state, word) -> items.count { it.state == state }.takeIf { it > 0 }?.let { "${Say.count(it).lowercase()} $word" } }
    return (if (parts.isEmpty()) "" else parts.joinToString(", ").replaceFirstChar { it.uppercase() } + ".\n") + "Nothing left open."
}
