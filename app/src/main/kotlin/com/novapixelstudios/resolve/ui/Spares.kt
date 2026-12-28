package com.novapixelstudios.resolve.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.design.Bead
import com.novapixelstudios.resolve.design.Choices
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Hoop
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Look
import com.novapixelstudios.resolve.design.RingArt
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.rememberRingArt
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.design.weave
import com.novapixelstudios.resolve.planner.Chain
import com.novapixelstudios.resolve.planner.Say
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What happens to a chain when a day is missed, with a spare link and without one. */
@Composable
fun SparesPage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val calm = LocalCalm.current
    val chain = shell.history.chain
    val art = rememberRingArt()
    val measurer = rememberDrawnText()
    var with by remember { mutableStateOf(true) }
    var again by remember { mutableIntStateOf(0) }
    val time = remember { Animatable(if (calm) 4f else 0f) }
    LaunchedEffect(with, again) {
        if (calm) return@LaunchedEffect
        time.snapTo(0f)
        launch { delay(720); shell.haptics.play(Feeling.PASS) }
        if (with) launch { delay(2050); shell.haptics.play(Feeling.LAND) }
        time.animateTo(4f, tween(4000, easing = LinearEasing))
    }
    Hero(
        bar = { BackBar("Spare links") },
        foot = {
            Headline("Miss a day,", if (with) "and the chain holds" else "and a new chain starts", Modifier.fillMaxWidth())
            Small(
                if (with) "A spare link takes its place by itself. Every seven days in a row earn one, and two can wait. ${have(chain)}"
                else "Your best and your active days stay where they are. Keep every must on the next two days, and the old chain comes back.",
                Modifier.fillMaxWidth().heightIn(min = 88.dp), size = 16,
            )
            Choices(listOf(Triple(true, "With a spare", null), Triple(false, "Without one", null)), with) { shell.tick(); if (it != with) with = it else again++ }
            SoftPill("Watch it again", Modifier.fillMaxWidth(), Icons.Undo, 56.dp) { again++ }
        },
    ) { room ->
        Box(
            Modifier.fillMaxSize().semantics { contentDescription = "Seven links, and one of them breaks" }
                .drawBehind { missed(art, measurer, look, room, time.value, with) },
        )
    }
}

/** What the user has right now. The picture is only an example. */
private fun have(chain: Chain): String {
    val own = when (chain.spares) { 0 -> "You have none yet." ; 1 -> "You have one." ; else -> "You have two." }
    return chain.nextSpare?.let { "$own The next comes in ${Say.days(it)}." } ?: own
}

private const val DAYS = "MTWTFSS"

private fun DrawScope.missed(art: RingArt, measurer: TextMeasurer, look: Look, room: Room, t: Float, with: Boolean) {
    val low = room.height < 265
    val y = room.top + room.height * if (low) .32f else .36f
    val r = min((min(room.width, 480f) - 40) / 10.7f, room.height * .16f)
    val step = r * 1.42f
    val x0 = room.x - step * 3
    val gone = ((t - .7f) / .6f).coerceIn(0f, 1f)
    val fly = soft(1.35f, 2.15f, t)
    val shut = if (with) soft(2f, 2.35f, t) else 0f
    val open = soft(.7f, 1.1f, t) * (1 - shut)
    val dim = if (with) 0f else soft(1.5f, 2.2f, t)
    val filled = with && fly >= 1

    val all = List(7) { i ->
        val side = if (i < 2) -1 else if (i > 2) 1 else 0
        val sag = open * if (side < 0) (2 - i) * 2f else (i - 2) * 1.2f
        val at = Hoop(Bead.DONE, x0 + i * step + side * open * r * .34f, y + sag, r)
        when {
            i == 2 && filled -> at.copy(bead = Bead.SPARE, r = r * (1 + .12f * (1 - soft(2.1f, 2.5f, t))))
            i == 2 -> at.copy(bead = Bead.MISSED, alpha = if (t < .1f) 1f else 1 - gone, y = y + gone * gone * room.height * .30f, turn = gone * .9f)
            i < 2 && dim > 0 -> at.copy(alpha = 1 - dim * .72f, y = at.y - dim * 6)
            else -> at
        }
    }
    if (filled) weave(art, all) else {
        weave(art, all.take(2))
        weave(art, all.drop(3))
        weave(art, listOf(all[2]))
    }
    fun word(text: String, x: Float, at: Float, color: Color, size: Int = 14, weight: Int = 520) {
        val m = measurer.measure(text, type(size, weight))
        drawText(m, color, Offset(x.dp.toPx() - m.size.width / 2f, at.dp.toPx() - m.size.height / 2f))
    }
    all.forEachIndexed { i, h -> word("${DAYS[i]}", if (i == 2) x0 + 2 * step else h.x, if (i == 2) y else h.y, look.ink) }
    if (dim > .4f) {
        val a = (dim - .4f) / .6f
        word("ended", x0 + step * .5f, y + r + 20, look.ink2.copy(alpha = a), 15)
        word("a new chain", x0 + step * 4.5f, y + r + 20, look.limeInk.copy(alpha = a), 15, 560)
    }

    // The two places for a spare link.
    val low2 = room.top + room.height * if (low) .80f else .78f
    val small = r * .62f
    fun slot(i: Int) = room.x + (i - .5f) * small * 2.7f
    for (i in 0..1) {
        val used = with && i == 1
        when {
            used && fly > 0 -> if (fly < 1) weave(art, listOf(Hoop(Bead.SPARE, between(slot(1), x0 + 2 * step, fly), between(low2, y, fly) - sin(fly * PI.toFloat()) * r * .9f, between(small, r, fly))))
            with -> weave(art, listOf(Hoop(Bead.SPARE, slot(i), low2, small)))
        }
        val empty = if (!with) 1f else if (used) soft(.2f, .6f, fly) else 0f
        if (empty > 0) drawCircle(look.ink3.copy(alpha = .55f * empty), small * .86f * density, Offset(slot(i).dp.toPx(), low2.dp.toPx()), style = Stroke(1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx()))))
    }
    if (!low) word(if (!with) "No spares left" else if (fly >= 1) "One spare left" else "Two spares", room.x, low2 + small + 22, look.ink2, 15, 450)
}
