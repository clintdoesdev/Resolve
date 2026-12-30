package com.novapixelstudios.resolve.design

import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private fun FloatArray.color(alpha: Float = 1f) = Color(this[0], this[1], this[2], alpha.coerceIn(0f, 1f))

/**
 * What can be seen through the glass, for phones that have no shaders: the screen again, a little larger, and turned over
 * in the edge, the way a ball of glass does it.
 */
internal fun ContentDrawScope.seeThrough(lens: Lens) {
    val r = lens.r * density
    val c = Offset(lens.x * density, lens.y * density)
    // It can not fade in, so it waits until the glass is there. At the bottom of the screen there is nothing to see through it.
    if (lens[Part.ALPHA] < .6f || c.y > size.height * .96f) return
    // Where the edge begins to turn the picture over, and how much larger the middle is. The shader has the same.
    val ball = lens[Part.BEND] * (1 - smooth(150f, 195f, lens.r))
    val edge = between(.84f, .78f, ball)
    val larger = between(1.22f, 1.43f, ball)
    val all = Path().apply { addOval(Rect(c, r)) }
    val middle = Path().apply { addOval(Rect(c, r * edge)) }
    clipPath(all) {
        clipPath(middle, ClipOp.Difference) { withTransform({ scale(-.72f, -.72f, c) }) { this@seeThrough.drawContent() } }
        clipPath(middle) { withTransform({ scale(larger, larger, c) }) { this@seeThrough.drawContent() } }
    }
}

/**
 * The same glass without the shader, for phones below Android 13 and for pictures the system draws, such as widgets.
 *
 * [room] is where the light in the room comes from, seen from the middle of the glass. The window there stays in its place,
 * so its picture slides over the glass when the glass moves.
 */
internal fun DrawScope.drawFlatLens(lens: Lens, dark: Boolean, room: Offset? = null) {
    val px = density
    val r = lens.r * px
    val c = Offset(lens.x * px, lens.y * px)
    val a = lens[Part.ALPHA].coerceIn(0f, 1f)
    val glow = lens[Part.GLOW]
    val aura = lens[Part.AURA] * glow
    val haze = lens[Part.HAZE]
    val big = smooth(170f, 300f, lens.r)
    // Up on the left of the middle. For the wide glass at the bottom it hangs further to the side, clear of the words there.
    val wall = size.maxDimension
    val window = room ?: (Offset(size.width / 2 - between(.58f, .86f, big) * wall, size.height / 2 - .60f * wall) - c)
    val body = if (dark) Color(.155f, .14f, .165f) else Color(1f, .985f, .98f)
    fun white(alpha: Float) = Color.White.copy(alpha = (alpha * a).coerceIn(0f, 1f))

    val round = Path().apply { addOval(Rect(c, r)) }

    // outside, because the glass is clear: a soft shadow and the light it throws
    clipPath(round, ClipOp.Difference) {
        val low = c + Offset(0f, r * .09f)
        val thrown = { d: Float -> exp((1 - d) * 4.2f) * aura }
        drawCircle(falling(low, r, .9f, 1.7f, Color.Black) { d -> exp(-((d - .9f) * 6.5f).pow(1.35f)) * (if (dark) .5f else .17f) * (1 - .4f * thrown(max(1f, d))) * a }, r * 1.7f, low)
        if (aura > .01f) {
            // Light adds up, so it is right on a black page and on a bright sky.
            drawCircle(falling(c, r, 1f, 2.3f, Color.Black) { d -> thrown(d) * .22f * a }, r * 2.3f, c)
            drawCircle(falling(c, r, 1f, 2.3f, lens.mid.color()) { d -> thrown(d) * .5f * a }, r * 2.3f, c, blendMode = BlendMode.Plus)
        }
    }
    clipPath(round) {
        // The body is clear, and only as milky as the words on it need. Seen from the side, thick glass takes light away.
        drawCircle(Brush.radialGradient(0f to body.copy(alpha = haze * .40f * a), .6f to body.copy(alpha = haze * .52f * a), 1f to body.copy(alpha = haze * .85f * a), center = c, radius = r), r, c)
        drawCircle(Brush.radialGradient(.62f to Color.Transparent, .84f to Color.Black.copy(alpha = (if (dark) .16f else .03f) * a), .97f to Color.Black.copy(alpha = (if (dark) .34f else .16f) * a), center = c, radius = r), r, c)
        if (glow > .01f && lens[Part.ARC] > .001f) drawLight(
            c + Offset(lens[Part.LIGHT_X] * px, lens[Part.LIGHT_Y] * px), lens[Part.LIGHT_RADIUS] * px, lens[Part.LIGHT_WIDTH] * px,
            lens[Part.FROM], lens[Part.ARC], lens[Part.TAPER], lens.soft, lens.mid, lens.hot, a * glow.coerceAtMost(1f),
        )
        // the room on the glass
        val to = atan2(window.y, window.x)
        // On a wide glass the light keeps its width, so it stays above the words.
        val keep = min(1f, 330 / lens.r)
        val edge = 1 - between(.052f, .030f * keep, big)
        val wide = between(.185f, .088f * keep, big)
        val shine = if (dark) .46f else .60f
        // A long thin one and a short wide one over each other get thin at both ends.
        crescent(c, r * edge, to, .34f, wide * .62f, white(shine))
        crescent(c, r * edge, to, .66f, wide * 1.1f, white(shine))
        crescent(c, r * edge, to + PI.toFloat(), .55f, between(.10f, .05f * keep, big), white(if (dark) .45f else .70f))
        // the light that went through gathers on the far side
        crescent(c, r * .95f, to + PI.toFloat(), .15f, .5f, (if (glow > .3f) lens.mid.color() else Color.White).copy(alpha = (if (dark) .10f else .34f) * a))
        pane(c, r, window, between(.12f, -.35f, big) * wall, (if (dark) .62f else .75f) * between(1f, .30f, big) * a, far = .17f * (1 - big) * a, small = lens.r < 30)
    }
    // the wall of the glass, a thin line that catches the light from both sides
    val far = Offset(window.x, window.y).let { it / it.getDistance().coerceAtLeast(1f) } * r
    val high = (if (dark) .80f else 1f)
    drawCircle(Brush.linearGradient(0f to white(high), .5f to white(high * .2f), 1f to white(high * .85f), start = c + far, end = c - far), r - .6f * px, c, style = Stroke(1.1f * px))
}

/** A round gradient that falls off from [from] to [to], both counted in radii of the glass. It ends at nothing, so there is no edge. */
private fun falling(c: Offset, r: Float, from: Float, to: Float, color: Color, strong: (Float) -> Float): Brush {
    val steps = 14
    val end = strong(to)
    return Brush.radialGradient(
        *Array(steps + 1) { i ->
            // More steps where it falls fast.
            val d = from + (to - from) * (i / steps.toFloat()).pow(1.6f)
            d / to to color.copy(alpha = (strong(d) - end * (d - from) / (to - from)).coerceIn(0f, 1f))
        },
        center = c, radius = r * to,
    )
}

private fun between(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun smooth(from: Float, to: Float, x: Float) = soft((x - from) / (to - from))

/**
 * A long light seen along the side of the glass, around the angle [to]: sharp at [r], fading inwards over [wide], which is
 * a part of [r]. [reach] is the cosine of how far it goes to either side.
 */
private fun DrawScope.crescent(c: Offset, r: Float, to: Float, reach: Float, wide: Float, color: Color) {
    if (r < 2f || color.alpha < .01f) return
    val steps = 6
    // From the inside to the edge it gets brighter, and from its middle to both ends weaker. The two are multiplied.
    val across = RadialGradient(
        c.x, c.y, r, IntArray(steps + 1) { color.copy(alpha = color.alpha * (it / steps.toFloat()).pow(1.5f)).toArgb() }, FloatArray(steps + 1) { 1 - wide + wide * it / steps }, Shader.TileMode.CLAMP,
    )
    val half = acos(reach) / (2 * PI.toFloat())
    val ends = 8
    val along = SweepGradient(
        c.x, c.y, IntArray(ends + 1) { Color.White.copy(alpha = soft(1 - abs(it - ends / 2f) / (ends / 2f))).toArgb() }, FloatArray(ends + 1) { .5f - half + 2 * half * it / ends },
    )
    along.setLocalMatrix(Matrix().apply { setRotate(to * 180 / PI.toFloat() + 180, c.x, c.y) })
    drawWhereBoth(across, along, r, c)
}

/** True where the phone can not paint with two gradients at once. Android 8 fills the circle with plain white instead. */
@VisibleForTesting
var oneGradient: Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.P

/** A circle with [across], but only as strong as [along] is there. */
private fun DrawScope.drawWhereBoth(across: Shader, along: Shader, r: Float, c: Offset) {
    if (!oneGradient) return drawCircle(ShaderBrush(ComposeShader(across, along, PorterDuff.Mode.DST_IN)), r, c)
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(c, r + 1), Paint())
        drawCircle(ShaderBrush(across), r, c)
        drawCircle(ShaderBrush(along), r + 1, c, blendMode = BlendMode.DstIn)
        canvas.restore()
    }
}

private fun soft(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/**
 * The window itself, small and bent, where the glass faces halfway between it and you. The [far] wall mirrors it too:
 * smaller, and the other way round. On a [small] glass its bars would only be a smudge.
 */
private fun DrawScope.pane(c: Offset, r: Float, window: Offset, depth: Float, alpha: Float, far: Float, small: Boolean = false) {
    val at = floatArrayOf(window.x, window.y, depth).normal()
    // Up and across, on a window that hangs straight.
    val up = floatArrayOf(-at[0] * at[1], 1 - at[1] * at[1], -at[2] * at[1]).normal()
    val across = floatArrayOf(up[1] * at[2] - up[2] * at[1], up[2] * at[0] - up[0] * at[2], up[0] * at[1] - up[1] * at[0])
    fun on(a: Float, b: Float, by: Float): Offset {
        val ray = FloatArray(3) { at[it] + across[it] * a + up[it] * b }.normal()
        val n = floatArrayOf(ray[0], ray[1], ray[2] + 1).normal()
        return c + Offset(n[0], n[1]) * (r * by)
    }
    val wide = .19f
    val high = .325f
    val columns = if (small) listOf(-wide * .6f to wide * .6f) else listOf(-wide to -.016f, .016f to wide)
    val rows = if (small) listOf(-high to high) else listOf(-high to -.058f, -.024f to high)
    fun mirror(by: Float, alpha: Float) {
        if (alpha < .01f) return
        val path = Path()
        for ((left, right) in columns) for ((top, bottom) in rows) {
            for (i in 0..5) on(left, top + (bottom - top) * i / 5, by).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) }
            for (i in 5 downTo 0) on(right, top + (bottom - top) * i / 5, by).let { path.lineTo(it.x, it.y) }
            path.close()
        }
        val fading = Brush.linearGradient(0f to Color.White.copy(alpha = alpha), 1f to Color.White.copy(alpha = alpha * .22f), start = on(0f, -high, by), end = on(0f, high, by))
        drawPath(path, fading)
        drawPath(path, Color.White.copy(alpha = alpha * .10f), style = Stroke(1.2f * density, join = StrokeJoin.Round))
    }
    mirror(1f, alpha)
    mirror(-1 / 1.15f, far)
}

private fun FloatArray.normal(): FloatArray = sqrt(this[0] * this[0] + this[1] * this[1] + this[2] * this[2]).coerceAtLeast(.0001f).let { n -> FloatArray(3) { this[it] / n } }

/** The light: a hot outer edge, a middle, and a soft inner edge. */
internal fun DrawScope.drawLight(
    c: Offset, radius: Float, width: Float, from: Float, arcOf: Float, taper: Float, soft: FloatArray, mid: FloatArray, hot: FloatArray, alpha: Float,
) {
    val arc = arcOf.coerceIn(0f, 1f)
    if (taper < .02f) return drawBand(c, radius, width, from, arc, soft, mid, hot, alpha)
    val steps = max(24, (120 * arc).toInt())
    val whole = arc > .995f
    // The two ends of a part of a ring are as soft as its inner edge. The ends of a whole ring lie over each other, so there is no seam.
    val end = if (whole || radius <= 0f) 0f else (1 - taper) * min(1.5f * width / radius, arc * PI.toFloat() * .8f)

    fun band(inner: Float, outer: Float, grow: Float): Path = Path().apply {
        fun point(i: Int, at: Float): Offset {
            val g = i / steps.toFloat()
            val angle = from - grow + g * (arc * 2 * PI.toFloat() + 2 * grow)
            val w = width * (1 - taper + taper * (.08f + .92f * sin(PI.toFloat() * g).coerceAtLeast(0f).pow(.85f)))
            val out = radius + at * w
            return Offset(c.x + cos(angle) * out, c.y + sin(angle) * out)
        }
        for (i in 0..steps) point(i, outer).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
        for (i in steps downTo 0) point(i, inner).let { lineTo(it.x, it.y) }
        close()
    }
    // Many thin steps from the soft inside to the hot edge look like one blurred light. Before Android 9 every step was
    // painted by the processor, so there are fewer.
    val layers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) 24 else 14
    var there = 0f
    for (i in 0 until layers) {
        val x = -2.5f + 3.1f * i / (layers - 1)
        val strong = smooth(-2.6f, -.25f, x)
        // Up to where it is whole, each step only adds what is missing. After that, it only changes the colour.
        val more = if (strong < .97f) (strong - there) / (1 - there) else .4f
        there = strong
        drawPath(band(x, .85f, if (whole) .02f else end * (.55f - .33f * (x + 2.5f))), lit(x, soft, mid, hot, alpha * more))
    }
}

/** The colour of the light at [x], counted in widths from its middle. The shader has the same. */
private fun lit(x: Float, soft: FloatArray, mid: FloatArray, hot: FloatArray, alpha: Float): Color {
    val warm = smooth(-1.5f, -.15f, x)
    val hottest = smooth(-.25f, .85f, x)
    fun mixed(k: Int) = (soft[k] + (mid[k] - soft[k]) * warm).let { it + (hot[k] - it) * hottest }
    return Color(mixed(0), mixed(1), mixed(2), alpha.coerceIn(0f, 1f))
}

/** An even band of light, or a part of one. It has the same colours at the same places as in the shader. */
private fun DrawScope.drawBand(c: Offset, radius: Float, width: Float, from: Float, arc: Float, soft: FloatArray, mid: FloatArray, hot: FloatArray, alpha: Float) {
    val end = radius + 1.15f * width
    if (radius < 2f || width < .1f) return
    val steps = 18
    fun x(i: Int) = -2.6f + 3.75f * i / steps
    val colors = IntArray(steps + 1) { i -> x(i).let { x -> lit(x, soft, mid, hot, alpha * smooth(-2.6f, -.25f, x) * (1 - smooth(.45f, 1.15f, x))).toArgb() } }
    val across = RadialGradient(c.x, c.y, end, colors, FloatArray(steps + 1) { ((radius + x(it) * width) / end).coerceIn(0f, 1f) }, Shader.TileMode.CLAMP)
    if (arc > .995f) return drawCircle(ShaderBrush(across), end, c)
    // Both ends are as soft as the inside of the light.
    val fade = min(.014f, arc * .4f)
    val on = Color.White.toArgb()
    val off = Color.Transparent.toArgb()
    val along = SweepGradient(c.x, c.y, intArrayOf(off, on, on, off, off), floatArrayOf(0f, fade, arc - fade, arc, 1f))
    along.setLocalMatrix(Matrix().apply { setRotate(from * 180 / PI.toFloat(), c.x, c.y) })
    drawWhereBoth(across, along, end, c)
}

private val Pearl = floatArrayOf(1f, 1f, 1f)
private val PearlEdge = floatArrayOf(1f, 1f, .86f)

/** The glass on the ember card, with [part] of its ring lit. */
@Composable
fun GlassOnEmber(part: Float, modifier: Modifier = Modifier) {
    val lit by animateFloatAsState(part.coerceIn(0f, 1f), tween(900), label = "glass on ember")
    Box(modifier) {
        Image(painterResource(R.drawable.glass_on_ember), null, Modifier.fillMaxSize(), colorFilter = LocalLook.current.accent.onGlass)
        Spacer(Modifier.fillMaxSize().drawBehind {
            val r = size.minDimension / 2 * (84f / 98f)
            if (lit > .003f) drawLight(center, r * .835f, r * .078f, Lens.TOP, lit, 0f, Pearl, Pearl, PearlEdge, 1f)
            // The same room is on this glass.
            val to = -2.25f
            for ((reach, wide) in listOf(.34f to .12f, .66f to .20f)) crescent(center, r * .948f, to, reach, wide, Color.White.copy(alpha = .42f))
            crescent(center, r * .948f, to + PI.toFloat(), .62f, .10f, Color.White.copy(alpha = .30f))
            pane(center, r, Offset(cos(to), sin(to)) * size.width, .26f * size.width, .62f, far = 0f)
        })
    }
}

/** The mark: a ring of light in glass. */
@Composable
fun Mark(modifier: Modifier = Modifier) = Image(painterResource(R.drawable.mark), null, modifier)
