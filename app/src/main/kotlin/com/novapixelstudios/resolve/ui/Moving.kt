package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.design.Icon
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.surface
import kotlin.math.sin
import kotlin.random.Random

/**
 * Seconds since [key] came, one step a frame, until [until] or while [running]. For people who asked for less movement it is
 * over at once.
 */
@Composable
fun seconds(key: Any? = Unit, until: Float = Float.MAX_VALUE, still: Float = if (until == Float.MAX_VALUE) 0f else until, running: Boolean = true): State<Float> {
    val calm = LocalCalm.current
    val t = remember(key) { mutableFloatStateOf(if (calm) still else 0f) }
    LaunchedEffect(key, running) {
        if (calm || !running) return@LaunchedEffect
        val from = withFrameNanos { it } - (t.floatValue * 1e9f).toLong()
        while (t.floatValue < until) withFrameNanos { t.floatValue = ((it - from) / 1e9f).coerceAtMost(until) }
    }
    return t
}

/** Comes up a little and into view once [on] is true. */
@Composable
fun Modifier.arrive(on: Boolean, delay: Int = 0, long: Int = 800): Modifier {
    val calm = LocalCalm.current
    val at = androidx.compose.animation.core.animateFloatAsState(
        if (on) 1f else 0f, androidx.compose.animation.core.tween(if (calm) 1 else long, delayMillis = if (calm) 0 else delay, easing = androidx.compose.animation.core.CubicBezierEasing(.2f, .8f, .2f, 1f)), label = "arrive",
    )
    return graphicsLayer { alpha = at.value; translationY = (1 - at.value) * 14.dp.toPx() }
}

/** Short lines of light that rise slowly, like above a fire. Where each one is follows from the time alone. */
class Embers(count: Int = 20) {
    private class One(val x: Float, val sway: Float, val speed: Float, val life: Float, val from: Float, val width: Float, val hot: Boolean)

    private val random = Random(3)
    private val all = List(count) { One(random.nextFloat(), random.nextFloat() * 6.28f, 16 + random.nextFloat() * 30, 8 + random.nextFloat() * 9, random.nextFloat() * 17, 1 + random.nextFloat(), random.nextFloat() < .7f) }

    fun draw(scope: DrawScope, t: Float, color: Color) = with(scope) {
        for (e in all) {
            val at = (t + e.from) % e.life
            val y = size.height + 10.dp.toPx() - at * e.speed * size.height / 844f * 1.6f
            val x = e.x * size.width + sin(at * .7f + e.sway) * 14.dp.toPx()
            val alpha = (1 - at / e.life) * (at / .6f).coerceAtMost(1f) * .85f
            if (alpha > .02f) drawLine(if (e.hot) color.copy(alpha = alpha) else Color(1f, .82f, .45f, alpha), Offset(x, y), Offset(x, y + e.speed * .12f * density), e.width * density, StrokeCap.Round)
        }
    }
}

/** A row for something that waits for an answer. */
@Composable
fun AskRow(title: String, sub: String, onClick: () -> Unit) {
    val look = LocalLook.current
    Row(
        Modifier.press(onClick = onClick).fillMaxWidth().surface(RoundedCornerShape(24.dp), look.emberWash, shade = false).padding(horizontal = 18.dp, vertical = 15.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) { Txt(title, Type.title, color = look.emberInk); Small(sub, color = look.emberInk) }
        Icon(Icons.ChevronRight, size = 20.dp, color = look.emberInk)
    }
}

/** A row that leads somewhere, with what is behind it. */
@Composable
fun GoRow(icon: ImageVector, title: String, sub: String, done: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    Row(
        Modifier.press(onClick = onClick).fillMaxWidth().heightIn(min = 66.dp).surface(RoundedCornerShape(24.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        Arrangement.spacedBy(13.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).background(if (done) look.limeWash else look.card2, CircleShape), Alignment.Center) { Icon(if (done) Icons.Check else icon, size = 20.dp, color = if (done) look.limeInk else look.ink) }
        Column(Modifier.weight(1f)) { Txt(title, Type.title, lines = 1); Small(sub, lines = 2) }
        Icon(Icons.ChevronRight, size = 18.dp, color = look.ink3)
    }
}
