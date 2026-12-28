package com.novapixelstudios.resolve.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.design.Feeling
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Part
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RingArt
import com.novapixelstudios.resolve.design.Sheet
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.rememberRingArt
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.Chain
import com.novapixelstudios.resolve.planner.Say
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The four that have a page. */
val MILES = listOf(7, 14, 30, 100)

private fun nameOf(n: Int): Pair<String, String> = when (n) {
    7 -> "One week" to "Seven days, and it holds."
    14 -> "Two weeks" to "Day after day. The chain is a circle now."
    30 -> "Thirty days" to "A whole month without a gap."
    else -> "One hundred days" to "More than a quarter of a year."
}

/** The day a run first came to [n]. */
private fun Chain.reached(n: Int): LocalDate? = links.firstOrNull { it.run >= n }?.date

/** The chain as a circle, at 7, 14, 30 and 100 days. One that was reached can be sent as a picture. */
@Composable
fun MilestonesPage(first: Int?) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val calm = LocalCalm.current
    val context = LocalContext.current
    val chain = shell.history.chain
    val art = rememberRingArt()
    var n by remember { mutableIntStateOf(first?.takeIf { it in MILES } ?: MILES.lastOrNull { it <= chain.best } ?: MILES.first()) }
    var card by remember { mutableStateOf<Bitmap?>(null) }
    val there = n <= chain.best
    val lit = if (there) n else chain.now.coerceAtMost(n)
    var t by remember { mutableFloatStateOf(0f) }
    var turn by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(n) {
        t = if (calm) 99f else 0f
        if (calm) return@LaunchedEffect
        val from = withFrameNanos { it }
        var last = from
        // The circle closes, turns a little further, and then lies still.
        while (t < 9f) withFrameNanos { now ->
            t = (now - from) / 1e9f
            turn += (now - last) / 1e9f * .05f * (1 - soft(6f, 9f, t))
            last = now
        }
    }

    Hero(
        bar = { BackBar("Milestones") },
        foot = {
            val (title, sub) = nameOf(n)
            Caption(title, if (there) sub else if (chain.now == 0) "It starts with one day." else "${Say.days(n - chain.now)} to go. You are at ${chain.now}.")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (m in MILES) {
                    val on = m == n
                    val done = m <= chain.best
                    Box(
                        Modifier.press("$m days${if (done) "" else ", not reached yet"}", Role.RadioButton, state = if (on) "On" else "Off") { if (!on) { n = m; shell.tick() } }
                            .size(52.dp).surface(CircleShape, if (on) look.solid else if (done) look.limeWash else look.card, shade = !on),
                        Alignment.Center,
                    ) { Txt("$m", type(16, 550, figures = true), color = if (on) look.onSolid else if (done) look.limeInk else look.ink2) }
                }
            }
        },
        button = {
            Pill("Share it", Modifier.fillMaxWidth(), Icons.Share, enabled = there) {
                shell.later { card = withContext(Dispatchers.Default) { milestoneCard(context, n, chain.reached(n) ?: shell.today) } }
            }
        },
        onTop = { room ->
            val r = inside(room, n)
            GlassNumber("$n", sub = "days", size = (r * if (n > 99) .64f else .72f).toInt().coerceIn(28, 76), subSize = if (n < 10) 13 else 15, modifier = Modifier.middleAt(room.x, room.y).clearAndSetSemantics { })
        },
    ) { room ->
        LaunchedEffect(room, n) {
            shell.glass.come(room.y, inside(room, n), Light.LIME, glow = 0f, aura = .3f, x = room.x)
            delay(if (calm) 1 else 1500)
            if (!there) return@LaunchedEffect
            shell.glass.shake(.05f)
            shell.glass.ease(Part.GLOW, .55f, 8f); shell.glass.ease(Part.AURA, 1.3f, 8f)
            shell.haptics.play(Feeling.LAND)
            delay(300)
            shell.glass.ease(Part.AURA, .5f, 1.6f); shell.glass.ease(Part.GLOW, .30f, 1.6f)
        }
        val radius = around(room, n)
        Box(Modifier.fillMaxSize().drawBehind { drawIntoCanvas { art.bracelet(it.nativeCanvas, room.x, room.y, radius, n, density, min(lit.toFloat(), t / 1.35f * n), turn) } })
    }
    card?.let { picture -> SharePicture(picture, "$n days in a row", "$n-days") { card = null } }
}

/** How big the circle can be with [n] links in it, and how much of that is left for the glass. */
private fun around(room: Room, n: Int): Float = min(min(room.width, 480f) * .39f, min(room.width * .475f, room.height * .485f) / (1 + RingArt.LINK * sin(PI.toFloat() / n)))
private fun inside(room: Room, n: Int): Float = around(room, n).let { max(44f, (it - RingArt.linkRadius(n, it)) * .97f) }

/** A picture, and the button that hands it to another app. */
@Composable
fun SharePicture(picture: Bitmap, about: String, name: String, onClose: () -> Unit) {
    val shell = LocalShell.current
    val context = LocalContext.current
    Sheet(onClose) {
        Image(
            remember(picture) { picture.asImageBitmap() }, about,
            Modifier.align(Alignment.CenterHorizontally).widthIn(max = 340.dp).fillMaxWidth().aspectRatio(picture.width.toFloat() / picture.height).clip(RoundedCornerShape(28.dp)),
        )
        Pill("Send the picture", Modifier.fillMaxWidth(), Icons.Share) { onClose(); shell.act { withContext(Dispatchers.IO) { Poster.share(context, picture, name) } } }
    }
}

private fun milestoneCard(context: Context, n: Int, date: LocalDate): Bitmap = Poster(context).run {
    glow(540f, 450f, 640f, 0xFFBED660.toInt(), 52)
    RingArt(true, Light.EMBER, 3f).bracelet(canvas, 180f, 153f, 98f, n, 3f)
    centred("$n", 459f + if (n < 10) 46f else 66f, if (n < 10) 130f else 190f, 300, track = -.04f)
    centred("${Say.days(n)} in a row", 934f, 58f, 540, track = -.01f)
    centred("RESOLVE, ${Say.date(date)} ${date.year}", 998f, 37f, 450, Poster.INK2)
    picture
}
