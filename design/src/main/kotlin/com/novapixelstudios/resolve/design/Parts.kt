package com.novapixelstudios.resolve.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

// ---- words

@Composable
fun Txt(
    text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = LocalLook.current.ink,
    align: TextAlign = TextAlign.Unspecified, lines: Int = Int.MAX_VALUE,
) = BasicText(text, modifier, style.copy(color = color, textAlign = align), maxLines = lines, overflow = TextOverflow.Ellipsis)

/** One line that gets a little smaller before it is cut, for words inside something that can not grow. */
@Composable
fun Fit(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = LocalLook.current.ink) = BasicText(
    text, modifier, style.copy(color = color, textAlign = TextAlign.Center), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize, stepSize = .5.sp),
)

@Composable
fun Txt(text: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier, color: Color = LocalLook.current.ink, align: TextAlign = TextAlign.Unspecified) =
    BasicText(text, modifier, style.copy(color = color, textAlign = align))

@Composable
fun Small(text: String, modifier: Modifier = Modifier, size: Int = 14, color: Color = LocalLook.current.ink2, align: TextAlign = TextAlign.Unspecified, figures: Boolean = false, lines: Int = Int.MAX_VALUE) =
    Txt(text, type(size, figures = figures), modifier, color, align, lines)

/** The headline of a page: a light line, then a heavier one. It is read out as one sentence. */
@Composable
fun Headline(light: String, strong: String, modifier: Modifier = Modifier, size: Int = 36, align: TextAlign = TextAlign.Unspecified) {
    val style = type(size, 350, 1.1f, -.025f)
    Txt(
        buildAnnotatedString {
            append(light)
            if (light.isNotEmpty() && strong.isNotEmpty()) append("\n")
            withStyle(SpanStyle(fontWeight = FontWeight(560))) { append(strong) }
        },
        style, modifier.semantics { heading() }, align = align,
    )
}

@Composable
fun Section(text: String, modifier: Modifier = Modifier) = Txt(text, Type.section, modifier.semantics { heading() })

@Composable
fun Label(text: String, modifier: Modifier = Modifier) = Txt(text, Type.label, modifier.padding(horizontal = 4.dp).semantics { heading() })

@Composable
fun Icon(icon: ImageVector, modifier: Modifier = Modifier, size: Dp = 22.dp, color: Color = LocalLook.current.ink, label: String? = null) =
    Image(icon, label, modifier.size(size), colorFilter = ColorFilter.tint(color))

// ---- surfaces

/** Cards have a hairline in the dark and a soft shadow in the light. */
@Composable
fun Modifier.surface(shape: Shape, color: Color = LocalLook.current.card, shade: Boolean = true): Modifier {
    val look = LocalLook.current
    return this
        .then(if (shade && !look.dark) Modifier.dropShadow(shape, Shadow(radius = 28.dp, color = Color(0x0F46233C), offset = DpOffset(0.dp, 8.dp))) else Modifier)
        .clip(shape)
        .background(color, shape)
        .then(if (shade && look.dark) Modifier.border(1.dp, look.edge, shape) else Modifier)
}

@Composable
fun Card(
    modifier: Modifier = Modifier, radius: Dp = 26.dp, padding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    color: Color = LocalLook.current.card, gap: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit,
) = Column(modifier.fillMaxWidth().surface(RoundedCornerShape(radius), color).padding(padding), Arrangement.spacedBy(gap), content = content)

/**
 * Something to press: it gives a little, and never shrinks below 48 dp for a finger. With [once], a second press right
 * after the first is a slip of the finger and does nothing. That is for buttons that write something down.
 */
@Composable
fun Modifier.press(
    label: String? = null, role: Role = Role.Button, enabled: Boolean = true, scale: Float = .97f, state: String? = null, once: Boolean = false, onClick: () -> Unit,
): Modifier {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val size by animateFloatAsState(if (down) scale else 1f, spring(dampingRatio = .6f, stiffness = 700f), label = "press")
    var resting by remember { mutableStateOf(false) }
    if (resting) LaunchedEffect(Unit) { delay(350); resting = false }
    return this
        .graphicsLayer { scaleX = size; scaleY = size }
        .clickable(touch, indication = null, enabled = enabled, role = role) {
            if (!resting) {
                resting = once
                onClick()
            }
        }
        .semantics {
            if (label != null) contentDescription = label
            if (state != null) stateDescription = state
        }
}

// ---- buttons

@Composable
fun Pill(
    text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, height: Dp = 58.dp, enabled: Boolean = true,
    color: Color = LocalLook.current.solid, ink: Color = LocalLook.current.onSolid, style: TextStyle = Type.button, onClick: () -> Unit,
) = Row(
    modifier.press(enabled = enabled, once = true, onClick = onClick).heightIn(min = height).clip(CircleShape)
        .background(if (enabled) color else color.copy(alpha = color.alpha * .38f).compositeOver(LocalLook.current.bg)).padding(horizontal = 20.dp),
    Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
) {
    if (icon != null) Icon(icon, size = 20.dp, color = ink)
    Txt(text, style, color = ink, align = TextAlign.Center, lines = 2)
}

/** The quieter button next to or under a [Pill]. */
@Composable
fun SoftPill(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, height: Dp = 50.dp, enabled: Boolean = true, onClick: () -> Unit) =
    Pill(text, modifier, icon, height, enabled, LocalLook.current.card2, LocalLook.current.ink, type(16, 530, 1.2f), onClick)

@Composable
fun RoundButton(
    icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = 48.dp, iconSize: Dp = 21.dp,
    color: Color = LocalLook.current.card, ink: Color = LocalLook.current.ink, shade: Boolean = true, onClick: () -> Unit,
) = Box(modifier.press(label, onClick = onClick).size(size).surface(CircleShape, color, shade), Alignment.Center) { Icon(icon, size = iconSize, color = ink) }

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    val color by animateColorAsState(if (on) look.solid else look.card, label = "chip")
    val ink by animateColorAsState(if (on) look.onSolid else look.ink, label = "chip ink")
    Box(
        modifier.press(role = Role.RadioButton, state = if (on) "On" else "Off", onClick = onClick).heightIn(min = 44.dp).surface(CircleShape, color, shade = !on).padding(horizontal = 17.dp),
        Alignment.Center,
    ) { Txt(text, type(15, 500), color = ink, lines = 1) }
}

/** Two to four choices in one bar. */
@Composable
fun <T> Choices(options: List<Triple<T, String, ImageVector?>>, chosen: T, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
    val look = LocalLook.current
    Row(modifier.fillMaxWidth().clip(CircleShape).background(look.card2).padding(5.dp), Arrangement.spacedBy(4.dp)) {
        for ((value, text, icon) in options) {
            val on = value == chosen
            val color by animateColorAsState(if (on) look.solid else Color.Transparent, label = "choice")
            val ink by animateColorAsState(if (on) look.onSolid else look.ink2, label = "choice ink")
            Row(
                Modifier.weight(1f).press(role = Role.RadioButton, state = if (on) "On" else "Off") { onChoose(value) }.heightIn(min = 48.dp).clip(CircleShape).background(color),
                Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
            ) {
                if (icon != null) Icon(icon, size = 18.dp, color = ink)
                Txt(text, type(16, 530), color = ink, lines = 1)
            }
        }
    }
}

// ---- rows

/** Where an item stands: a tick, an arrow, a cross, or an empty ring. The shape says it, the colour repeats it. */
enum class Dot { OPEN, DONE, MOVED, DROPPED }

@Composable
fun StateDot(dot: Dot, modifier: Modifier = Modifier, size: Dp = 28.dp) {
    val look = LocalLook.current
    when (dot) {
        Dot.OPEN -> Box(modifier.size(size).border(1.75.dp, look.ink3, CircleShape))
        else -> {
            val (wash, ink, icon) = when (dot) {
                Dot.DONE -> Triple(look.limeWash, look.limeInk, Icons.Check)
                Dot.MOVED -> Triple(look.violetWash, look.violetInk, Icons.ArrowRight)
                else -> Triple(look.card2, look.ink2, Icons.Close)
            }
            Box(modifier.size(size).clip(CircleShape).background(wash), Alignment.Center) { Icon(icon, size = size * .58f, color = ink) }
        }
    }
}

/** One line of a day: when, what, and where it stands. */
@Composable
fun ItemRow(
    time: String?, title: String, sub: String, modifier: Modifier = Modifier, quiet: Boolean = false, plain: Boolean = false,
    end: @Composable () -> Unit = {}, onClick: (() -> Unit)? = null,
) {
    val look = LocalLook.current
    Row(
        modifier.then(if (onClick != null) Modifier.press(onClick = onClick) else Modifier).fillMaxWidth().heightIn(min = 72.dp)
            .surface(RoundedCornerShape(24.dp), if (plain) Color.Transparent else look.card).padding(horizontal = 16.dp, vertical = 14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        if (time != null) Txt(time, Type.figure, Modifier.widthIn(min = 46.dp), look.ink2, lines = 1)
        Column(Modifier.weight(1f)) {
            Txt(title, Type.title, color = if (quiet) look.ink2 else look.ink, lines = 2)
            if (sub.isNotEmpty()) Small(sub, lines = 2)
        }
        end()
    }
}

/** One line in a settings card. */
@Composable
fun SettingRow(icon: ImageVector, title: String, value: String = "", warn: Boolean = false, end: @Composable (() -> Unit)? = null, sub: String? = null, onClick: () -> Unit) {
    val look = LocalLook.current
    Row(
        Modifier.press(onClick = onClick).fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 9.dp),
        Arrangement.spacedBy(13.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(look.card2), Alignment.Center) { Icon(icon, size = 20.dp) }
        Column(Modifier.weight(1f)) {
            Txt(title, Type.title)
            if (sub != null) Small(sub)
        }
        if (value.isNotEmpty()) Small(value, size = 15, color = if (warn) look.emberInk else look.ink2, lines = 1, modifier = Modifier.widthIn(max = 150.dp))
        if (end != null) end() else Icon(Icons.ChevronRight, size = 18.dp, color = look.ink3)
    }
}

@Composable
fun Switch(on: Boolean, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val at by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = .7f, stiffness = 500f), label = "switch")
    val color by animateColorAsState(if (on) look.solid else look.track, label = "switch color")
    val knob by animateColorAsState(if (on) look.onSolid else look.ink2, label = "knob")
    Box(modifier.size(50.dp, 30.dp).clip(CircleShape).background(color).semantics { role = Role.Switch; stateDescription = if (on) "On" else "Off" }) {
        Box(Modifier.padding(4.dp).graphicsLayer { translationX = 20.dp.toPx() * at }.size(22.dp).clip(CircleShape).background(knob))
    }
}

// ---- measures

/** A ring that fills. [content] sits in the middle. */
@Composable
fun Gauge(
    size: Dp, part: Float, width: Dp, color: Color, modifier: Modifier = Modifier, track: Color = LocalLook.current.track, from: Float = -90f,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val fill by animateFloatAsState(part.coerceIn(0f, 1f), tween(900), label = "gauge")
    Box(
        modifier.size(size).drawBehind {
            val w = width.toPx()
            val box = Size(this.size.width - w, this.size.height - w)
            drawArc(track, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
            if (fill > 0) drawArc(color, from, 360f * fill, false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
        },
        Alignment.Center, content = content,
    )
}

/** A bar that fills, with an optional mark for where it should be. */
@Composable
fun Bar(part: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp, mark: Float? = null) {
    val look = LocalLook.current
    val fill by animateFloatAsState(part.coerceIn(0f, 1f), tween(700), label = "bar")
    Box(
        modifier.fillMaxWidth().height(height).drawBehind {
            val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
            drawRoundRect(look.track, cornerRadius = r)
            if (fill > 0) drawRoundRect(color, size = Size(size.width * fill, size.height), cornerRadius = r)
            if (mark != null) {
                val w = 2.dp.toPx()
                drawRoundRect(look.ink, Offset((size.width * mark.coerceIn(0f, 1f) - w / 2).coerceIn(0f, size.width - w), -4.dp.toPx()), Size(w, size.height + 8.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(w / 2))
            }
        },
    )
}

@Composable
fun Tag(text: String, wash: Color, ink: Color, modifier: Modifier = Modifier, height: Dp = 26.dp, size: Int = 13) =
    Box(modifier.heightIn(min = height).clip(CircleShape).background(wash).padding(horizontal = if (height > 30.dp) 15.dp else 10.dp), Alignment.Center) {
        Txt(text, type(size, 560), color = ink, lines = 1)
    }

// ---- page furniture

/** The row at the top of a page: something on each side and the name of the page between them. */
@Composable
fun TopBar(title: String, modifier: Modifier = Modifier, sub: String? = null, start: @Composable () -> Unit = {}, end: @Composable () -> Unit = {}) = Row(
    modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Box(Modifier.widthIn(min = 48.dp)) { start() }
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        if (title.isNotEmpty()) Txt(title, Type.title, Modifier.semantics { heading() }, align = TextAlign.Center, lines = 1)
        if (sub != null) Small(sub)
    }
    Box(Modifier.widthIn(min = 48.dp), Alignment.CenterEnd) { end() }
}

/** The name of a page on the left, for the tabs. */
@Composable
fun TabTitle(title: String, end: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Txt(title, type(32, 540, 1.1f, -.025f), Modifier.weight(1f).semantics { heading() })
    end()
}

/** Hairline between two things side by side. */
@Composable
fun Divider(modifier: Modifier = Modifier, color: Color = LocalLook.current.line) = Box(modifier.background(color, RectangleShape))

/** A straight gradient at an angle, measured the way CSS does: 0 points up, 90 points right. */
private class Slant(private val degrees: Float, private val stops: Array<Pair<Float, Color>>) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val a = degrees * PI.toFloat() / 180
        val half = (abs(size.width * sin(a)) + abs(size.height * cos(a))) / 2
        val way = Offset(sin(a), -cos(a)) * half
        val middle = Offset(size.width / 2, size.height / 2)
        return LinearGradientShader(middle - way, middle + way, stops.map { it.second }, stops.map { it.first })
    }
}

val EmberCardBrush: Brush = Slant(72f, EmberCard)
val EmberButtonBrush: Brush = Slant(145f, EmberButton)
