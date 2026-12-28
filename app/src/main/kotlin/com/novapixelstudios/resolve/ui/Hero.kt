package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.type
import kotlin.math.roundToInt

/** The free middle of a page that is mostly one picture. All of it is in dp, from the top left of the screen. */
@Immutable
data class Room(val width: Float, val top: Float, val bottom: Float) {
    val height: Float get() = bottom - top
    val x: Float get() = width / 2
    val y: Float get() = (top + bottom) / 2
}

/** How sharp the page is: 0 while it comes or goes, 1 when it is there. What lies on top of the glass follows it. */
val LocalSharp = compositionLocalOf<State<Float>> { mutableFloatStateOf(1f) }

/** Something a page draws on top of the glass. The glass would bend it, and a number has to stay sharp. */
class Over(val content: @Composable BoxScope.() -> Unit)

/** Keeps [content] on top of the glass for as long as this page is there. */
@Composable
fun OverGlass(content: @Composable BoxScope.() -> Unit) {
    val shell = LocalShell.current
    val sharp = LocalSharp.current
    val now by rememberUpdatedState(content)
    DisposableEffect(shell) {
        val layer = Over { Box(Modifier.fillMaxSize().graphicsLayer { alpha = sharp.value }) { CompositionLocalProvider(LocalSharp provides sharp) { now() } } }
        shell.over += layer
        onDispose { shell.over -= layer }
    }
}

/**
 * A page built around the glass: a bar at the top, words and buttons at the bottom, and everything between them for one
 * picture. [scene] is drawn under the glass and [onTop] over it. When the words need more room than there is, they scroll,
 * the picture keeps at least [least], and [button] stays where a thumb finds it. On a phone that lies on its side the picture
 * is on the left and the words are next to it.
 */
@Composable
fun Hero(
    bar: @Composable () -> Unit,
    foot: @Composable ColumnScope.() -> Unit,
    button: (@Composable ColumnScope.() -> Unit)? = null,
    least: Dp = 176.dp,
    gap: Dp = 18.dp,
    /** Room for the glass that waits at the bottom, for pages that end in a pull. */
    clear: Dp = 0.dp,
    onTop: (@Composable BoxScope.(Room) -> Unit)? = null,
    scene: @Composable BoxScope.(Room) -> Unit = {},
) {
    var room by remember { mutableStateOf<Room?>(null) }
    val bottom = bottomInset()
    val beside = LocalWindowInfo.current.containerDpSize.let { it.height < 480.dp && it.width > it.height * 1.2f }
    val edges = WindowInsets.statusBars.union(WindowInsets.displayCutout).union(WindowInsets.navigationBars)
    val wide = Modifier.widthIn(max = 560.dp).fillMaxWidth()
    val (left, right) = if (beside) 28.dp to 28.dp else 20.dp to 20.dp
    Box(Modifier.fillMaxSize()) {
        room?.let { scene(it) }
        Layout(
            contents = listOf(
                {
                    Box(
                        Modifier.windowInsetsPadding(edges.only(WindowInsetsSides.Top + if (beside) WindowInsetsSides.Start else WindowInsetsSides.Horizontal))
                            .then(wide).padding(start = 20.dp, end = right, top = 14.dp),
                    ) { bar() }
                },
                {
                    val scroll = rememberScrollState()
                    Column(
                        (if (beside) Modifier.windowInsetsPadding(edges.only(WindowInsetsSides.Top + WindowInsetsSides.End)) else Modifier).then(wide)
                            .fadeWhile { scroll.canScrollForward }.verticalScroll(scroll)
                            .padding(start = left, end = 20.dp, top = if (beside) 20.dp else 0.dp, bottom = if (button != null) 0.dp else 20.dp + bottom + clear),
                        Arrangement.spacedBy(gap), Alignment.CenterHorizontally, foot,
                    )
                },
                {
                    if (button != null) Column(
                        (if (beside) Modifier.windowInsetsPadding(edges.only(WindowInsetsSides.End)) else Modifier).then(wide)
                            .padding(start = left, end = 20.dp, top = gap, bottom = 20.dp + bottom + clear),
                        Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally, button,
                    )
                },
            ),
        ) { (barAt, footAt, buttonAt), c ->
            val part = if (beside) c.maxWidth / 2 else c.maxWidth
            val loose = Constraints(maxWidth = part, maxHeight = c.maxHeight)
            val head = barAt.first().measure(loose)
            val last = buttonAt.firstOrNull()?.measure(loose)
            val low = last?.height ?: 0
            val most = if (beside) c.maxHeight - low else (c.maxHeight - head.height - low - least.roundToPx()).coerceAtLeast(120.dp.roundToPx())
            val words = footAt.first().measure(loose.copy(maxHeight = most))
            val next = Room(part / density, head.height / density, if (beside) c.maxHeight / density - 16 - bottom.value else (c.maxHeight - words.height - low) / density)
            layout(c.maxWidth, c.maxHeight) {
                if (room != next) room = next
                head.place((part - head.width) / 2, 0)
                val from = if (beside) part else 0
                words.place(from + (part - words.width) / 2, if (beside) (c.maxHeight - low - words.height) / 2 else c.maxHeight - words.height - low)
                last?.place(from + (part - last.width) / 2, c.maxHeight - low)
            }
        }
    }
    if (onTop != null) OverGlass { room?.let { onTop(it) } }
}

/** Lets the last bit fade out while there is more below it. */
private fun Modifier.fadeWhile(more: () -> Boolean): Modifier = graphicsLayer { compositingStrategy = if (more()) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent {
    drawContent()
    if (more()) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - 36.dp.toPx(), size.height), blendMode = BlendMode.DstIn)
}

/** Puts something with its middle at [x] and [y], in dp from the top left of the screen. */
fun Modifier.middleAt(x: Float, y: Float): Modifier = layout { measurable, c ->
    val it = measurable.measure(Constraints())
    layout(c.maxWidth, c.maxHeight) { it.place((x * density - it.width / 2f).roundToInt(), (y * density - it.height / 2f).roundToInt()) }
}

/** Words inside the glass keep their size when the text of the phone gets bigger: the glass can not grow with them. */
@Composable
fun TextStyle.inGlass(): TextStyle = LocalDensity.current.fontScale.let { if (it > 1) copy(fontSize = fontSize / it) else this }

/** For words that are part of a drawing. They keep their size as well. */
@Composable
fun rememberDrawnText(): TextMeasurer {
    val density = LocalDensity.current
    val fonts = LocalFontFamilyResolver.current
    val way = LocalLayoutDirection.current
    return remember(density, fonts, way) { TextMeasurer(fonts, Density(density.density, 1f), way) }
}

/** The two lines under a picture. */
@Composable
fun Caption(title: String, sub: String, modifier: Modifier = Modifier, size: Int = 32) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    Txt(title, type(size, 540, 1.1f, -.025f), Modifier.semantics { heading() }, align = TextAlign.Center)
    if (sub.isNotEmpty()) Small(sub, size = 16, align = TextAlign.Center)
}

/** Smooth steps, the way every movement in here starts and ends. */
internal fun soft(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
internal fun soft(from: Float, to: Float, t: Float): Float = soft((t - from) / (to - from))
internal fun between(a: Float, b: Float, t: Float): Float = a + (b - a) * t
