package com.novapixelstudios.resolve.guide

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.design.Gauge
import com.novapixelstudios.resolve.design.LocalCalm
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.ui.Shell
import kotlin.math.roundToInt

/** What a card says. It stays the same while the card fades out, when the guide has already moved on. */
private data class Shown(val tip: Tip, val at: Int, val count: Int) {
    val last: Boolean get() = at == count - 1
}

/**
 * The pop-up itself: everything goes dim except the thing it is about, a ring of light closes around that, and a card
 * next to it says one thing.
 */
@Composable
fun PopUps(shell: Shell) {
    val guide = shell.guide
    val tip = guide.tip
    var shown by remember { mutableStateOf<Shown?>(null) }
    if (tip != null) shown = Shown(tip, guide.at, guide.tips.size)
    val seen by animateFloatAsState(if (tip != null) 1f else 0f, tween(if (tip != null) 320 else 200), label = "pop-up")
    val current = shown ?: return
    if (tip == null && seen < .01f) return

    BackHandler(enabled = tip != null) { if (guide.at > 0) guide.back() else guide.end() }
    // The page may still be coming in, so the target is looked up again until it is there.
    LaunchedEffect(tip) {
        if (tip == null) return@LaunchedEffect
        repeat(30) { if (guide.rect == null) withFrameNanos { } }
        guide.reveal()
    }

    val look = LocalLook.current
    val calm = LocalCalm.current
    BoxWithConstraints(
        Modifier.fillMaxSize().graphicsLayer { alpha = seen }
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = tip != null) { shell.haptics.play(com.novapixelstudios.resolve.design.Feeling.TICK) },
    ) {
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val density = androidx.compose.ui.platform.LocalDensity.current
        val pad = with(density) { 8.dp.toPx() }
        val edge = with(density) { 6.dp.toPx() }
        val target = guide.rect
        val goal = target?.let { Rect((it.left - pad).coerceAtLeast(edge), it.top - pad, (it.right + pad).coerceAtMost(w - edge), it.bottom + pad) }
            ?: Rect(Offset(w / 2f, h * .42f), 1f)
        val hole by animateRectAsState(goal, if (calm) tween(0) else spring(dampingRatio = .82f, stiffness = 260f), label = "hole")
        val ring = remember { Animatable(0f) }
        LaunchedEffect(tip) {
            ring.snapTo(if (calm) 1f else 0f)
            ring.animateTo(1f, tween(720))
        }
        val scrim = if (look.dark) Color(0xC7050407) else Color(0x99120E16)
        Box(
            Modifier.fillMaxSize().drawBehind {
                val round = CornerRadius((hole.minDimension / 2).coerceAtMost(30.dp.toPx()))
                val path = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    if (goal.width > 4) addRoundRect(RoundRect(hole, round))
                }
                drawPath(path, scrim)
                if (goal.width > 4) {
                    val line = Path().apply { addRoundRect(RoundRect(hole, round)) }
                    drawPath(line, look.ember.copy(alpha = .22f * ring.value), style = Stroke(9.dp.toPx()))
                    val measure = androidx.compose.ui.graphics.PathMeasure().apply { setPath(line, true) }
                    val part = Path()
                    measure.getSegment(0f, measure.length * ring.value, part, true)
                    drawPath(part, look.ember, style = Stroke(2.5.dp.toPx()))
                }
            },
        )

        var card by remember { mutableIntStateOf(0) }
        val gap = with(density) { 16.dp.roundToPx() }
        val under = hole.bottom + gap + card <= h - with(density) { 24.dp.toPx() }
        val over = hole.top - gap - card >= with(density) { 30.dp.toPx() }
        val y = when {
            goal.width <= 4 -> (h - card) / 2
            under && (hole.center.y < h / 2 || !over) -> (hole.bottom + gap).roundToInt()
            over -> (hole.top - gap - card).roundToInt()
            // Something as tall as the screen: the card lies over its lower part.
            else -> (h - card - with(density) { 28.dp.roundToPx() })
        }
        Card(
            current, guide,
            Modifier.widthIn(max = 420.dp).fillMaxWidth().align(Alignment.TopCenter).offset { IntOffset(0, y) }.padding(horizontal = 20.dp).onSizeChanged { card = it.height },
        )
    }
}

@Composable
private fun Card(shown: Shown, guide: Guide, modifier: Modifier) {
    val look = LocalLook.current
    val (tip, at, count) = shown
    Column(
        modifier.clip(RoundedCornerShape(30.dp)).background(if (look.dark) Color(0xFF232027) else Color.White)
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .semantics { paneTitle = "Tip"; liveRegion = LiveRegionMode.Polite }.padding(start = 20.dp, end = 14.dp, top = 18.dp, bottom = 14.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Txt(tip.title, type(20, 560, 1.15f, -.01f), Modifier.weight(1f))
            if (count > 1) Gauge(30.dp, (at + 1f) / count, 3.dp, look.ember, Modifier.padding(end = 6.dp)) {
                Txt("${at + 1}", type(12, 560), color = look.ink2)
            }
        }
        Small(tip.text, Modifier.padding(end = 6.dp), size = 15)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            if (count > 1 && !shown.last) Quiet("Skip", Modifier.offset(x = (-12).dp)) { guide.end() }
            Box(Modifier.weight(1f))
            if (at > 0) Quiet("Back") { guide.back() }
            Pill(if (shown.last) (if (count > 1) "Start my day" else "Got it") else "Next", height = 48.dp, style = type(16, 560, 1.2f)) { guide.next() }
        }
    }
}

@Composable
private fun Quiet(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(modifier.press(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp), Alignment.Center) {
    Txt(text, type(16, 530), color = LocalLook.current.ink2)
}
