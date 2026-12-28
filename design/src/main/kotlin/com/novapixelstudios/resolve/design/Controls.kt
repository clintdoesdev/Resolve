package com.novapixelstudios.resolve.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/** A slider with whole steps. [say] turns a value into words for a screen reader. */
@Composable
fun SlideBar(
    value: Int, steps: IntProgression, label: String, modifier: Modifier = Modifier, color: Color = LocalLook.current.ink, knob: Dp = 30.dp,
    say: (Int) -> String = { it.toString() }, onChange: (Int) -> Unit,
) {
    val look = LocalLook.current
    val last = (steps.last - steps.first) / steps.step
    val at by animateFloatAsState(((value - steps.first) / steps.step.toFloat() / last).coerceIn(0f, 1f), spring(dampingRatio = .8f, stiffness = 900f), label = "slide")
    val change by rememberUpdatedState(onChange)
    val current by rememberUpdatedState(value)
    BoxWithConstraints(
        modifier.fillMaxWidth().height(48.dp).semantics {
            contentDescription = label
            stateDescription = say(value)
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), steps.first.toFloat()..steps.last.toFloat(), last - 1)
            setProgress { to -> change((steps.first + ((to - steps.first) / steps.step).roundToInt() * steps.step).coerceIn(steps.first, steps.last)); true }
        }.pointerInput(steps) {
            fun pick(x: Float) {
                val i = (x / size.width * last).roundToInt().coerceIn(0, last)
                val next = steps.first + i * steps.step
                if (next != current) change(next)
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                pick(down.position.x)
                down.consume()
                horizontalDrag(down.id) { pick(it.position.x); it.consume() }
            }
        },
        Alignment.CenterStart,
    ) {
        val wide = maxWidth
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(look.track))
        Box(Modifier.width(wide * at).height(6.dp).clip(CircleShape).background(color))
        Box(
            Modifier.offset { IntOffset((wide * at - knob / 2).roundToPx(), 0) }.size(knob).dropShadow(CircleShape, Shadow(18.dp, Color.Black.copy(alpha = if (look.dark) .45f else .2f), offset = DpOffset(0.dp, 6.dp)))
                .clip(CircleShape).background(look.solid),
        )
    }
}

/** A box that opens something: a date, a time, a goal. */
@Composable
fun Field(icon: ImageVector?, text: String, modifier: Modifier = Modifier, value: String? = null, arrow: Boolean = false, label: String? = null, onClick: () -> Unit) {
    val look = LocalLook.current
    Row(
        modifier.press(label, onClick = onClick).heightIn(min = 56.dp).surface(RoundedCornerShape(24.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, size = 20.dp, color = look.ink2)
        Txt(text, type(17, 530, 1.25f, -.005f), Modifier.weight(1f), lines = 2)
        if (value != null) Small(value, size = 16, lines = 1, modifier = Modifier.widthIn(max = 170.dp))
        if (arrow) Icon(Icons.ChevronRight, size = 18.dp, color = look.ink3)
    }
}

// ---- the bar with the four tabs

data class Tab(val icon: ImageVector, val name: String)

/**
 * The four tabs and the add button. Everything has to fit on a phone of 360 dp, so on a narrow one the parts move closer,
 * and the words stop growing before they push a tab out.
 */
@Composable
fun NavBar(
    tabs: List<Tab>, active: Int, addLabel: String, modifier: Modifier = Modifier, tabAt: @Composable (Int) -> Modifier = { Modifier }, addAt: Modifier = Modifier,
    onTab: (Int) -> Unit, onAdd: () -> Unit,
) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val look = LocalLook.current
    val narrow = maxWidth < 385.dp
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.15f))) {
        Row(Modifier.fillMaxWidth().padding(horizontal = if (narrow) 12.dp else 16.dp), Arrangement.spacedBy(if (narrow) 8.dp else 10.dp), Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(66.dp)
                    .dropShadow(CircleShape, Shadow(if (look.dark) 44.dp else 40.dp, if (look.dark) Color(0x73000000) else Color(0x333C1E32), offset = DpOffset(0.dp, 18.dp)))
                    .clip(CircleShape).background(look.bar).border(1.dp, look.barEdge, CircleShape).padding(horizontal = 6.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { i, tab ->
                    val on = i == active
                    val color by animateColorAsState(if (on) look.barOn else Color.Transparent, label = "tab")
                    val ink by animateColorAsState(if (on) look.onBarOn else look.barInk, label = "tab ink")
                    Row(
                        tabAt(i).press(tab.name, Role.Tab, state = if (on) "Selected" else null) { onTab(i) }.height(54.dp).widthIn(min = if (narrow) 43.dp else 48.dp).clip(CircleShape).background(color)
                            .padding(horizontal = if (narrow) 11.dp else 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(tab.icon, size = 21.dp, color = ink)
                        AnimatedVisibility(on, enter = expandHorizontally(tween(380)) + fadeIn(tween(380)), exit = shrinkHorizontally(tween(300)) + fadeOut(tween(150))) {
                            Txt(tab.name, type(15, 530, 1.2f), Modifier.padding(start = if (narrow) 7.dp else 8.dp), color = ink, lines = 1)
                        }
                    }
                }
            }
            Box(
                addAt.press(addLabel, onClick = onAdd).size(if (narrow) 62.dp else 66.dp)
                    .dropShadow(CircleShape, Shadow(30.dp, look.accent.glow, offset = DpOffset(0.dp, 12.dp)))
                    .clip(CircleShape).background(look.accent.buttonBrush).border(1.dp, Color.White.copy(alpha = .18f), CircleShape),
                Alignment.Center,
            ) { Icon(Icons.Plus, size = 26.dp, color = Color.White) }
        }
    }
}

// ---- a short message at the top, with a way back

data class Notice(val text: String, val action: String? = null, val onAction: () -> Unit = {}, val id: Long = System.nanoTime())

@Composable
fun NoticeHost(notice: Notice?, modifier: Modifier = Modifier, onGone: () -> Unit) {
    val look = LocalLook.current
    var shown by remember { mutableStateOf(notice) }
    if (notice != null) shown = notice
    LaunchedEffect(notice?.id) {
        if (notice != null) {
            kotlinx.coroutines.delay(if (notice.action != null) 5200 else 2600)
            onGone()
        }
    }
    val at by animateFloatAsState(if (notice != null) 1f else 0f, spring(dampingRatio = .75f, stiffness = 260f), label = "notice")
    val s = shown ?: return
    Row(
        modifier.widthIn(max = 420.dp).graphicsLayer { translationY = (at - 1) * 120.dp.toPx(); alpha = at.coerceIn(0f, 1f) }
            .clip(RoundedCornerShape(26.dp)).background(look.solid).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(s.text, type(15, 530), Modifier.weight(1f, fill = false).padding(start = 20.dp, end = if (s.action == null) 20.dp else 6.dp, top = 13.dp, bottom = 13.dp), color = look.onSolid, align = TextAlign.Center)
        if (s.action != null) Txt(
            s.action, type(15, 600),
            Modifier.clickable(role = Role.Button) { s.onAction(); onGone() }.heightIn(min = 48.dp).padding(start = 10.dp, end = 20.dp, top = 14.dp, bottom = 14.dp),
            color = if (look.dark) look.accent.deep else look.accent.ink,
        )
    }
}

// ---- a sheet from the bottom

@Composable
fun Sheet(onClose: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val look = LocalLook.current
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var up by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { up = true }
        val at by animateFloatAsState(if (up) 0f else 1f, spring(dampingRatio = .85f, stiffness = 320f), label = "sheet")
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close", onClick = onClose), Alignment.BottomCenter) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().graphicsLayer { translationY = size.height * at }
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .clip(RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)).background(if (look.dark) Color(0xFF17151A) else look.bg)
                    .windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 22.dp),
                Arrangement.spacedBy(16.dp),
            ) {
                if (title != null) Section(title)
                content()
            }
        }
    }
}

// ---- wheels for a time

@Composable
private fun Wheel(count: Int, chosen: Int, label: String, modifier: Modifier = Modifier, text: (Int) -> String, onChange: (Int) -> Unit) {
    val look = LocalLook.current
    val row = 50.dp
    val list = rememberLazyListState(chosen)
    val change by rememberUpdatedState(onChange)
    val middle by remember(list) { derivedStateOf { list.firstVisibleItemIndex } }
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress to list.firstVisibleItemIndex }.distinctUntilChanged().filter { !it.first }.collect { change(it.second.coerceIn(0, count - 1)) }
    }
    LazyColumn(
        modifier.height(row * 3).semantics {
            contentDescription = label
            stateDescription = text(chosen)
            progressBarRangeInfo = ProgressBarRangeInfo(chosen.toFloat(), 0f..(count - 1f), count - 2)
            setProgress { list.requestScrollToItem(it.roundToInt().coerceIn(0, count - 1)); true }
        },
        list, contentPadding = PaddingValues(vertical = row), flingBehavior = rememberSnapFlingBehavior(list), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(count) { i ->
            val far = abs(i - middle)
            Box(Modifier.height(row).width(84.dp), Alignment.Center) {
                Txt(text(i), type(if (far == 0) 40 else 26, if (far == 0) 350 else 300, 1.1f, -.03f, figures = true), color = if (far == 0) look.ink else look.ink3)
            }
        }
    }
}

/** Hours and minutes on two wheels. Minutes go in fives. */
@Composable
fun TimeWheels(hour: Int, minute: Int, modifier: Modifier = Modifier, onChange: (Int, Int) -> Unit) {
    val look = LocalLook.current
    var h by remember { mutableIntStateOf(hour) }
    var m by remember { mutableIntStateOf(minute / 5) }
    Box(modifier.fillMaxWidth(), Alignment.Center) {
        Box(Modifier.width(216.dp).height(58.dp).clip(RoundedCornerShape(24.dp)).background(look.card2))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Wheel(24, h, "Hour", text = { "%02d".format(it) }) { h = it; onChange(h, m * 5) }
            Txt(":", type(34, 350, 1.1f))
            Wheel(12, m, "Minute", text = { "%02d".format(it * 5) }) { m = it; onChange(h, m * 5) }
        }
    }
}

@Composable
fun Gap(height: Dp) = Spacer(Modifier.height(height))
