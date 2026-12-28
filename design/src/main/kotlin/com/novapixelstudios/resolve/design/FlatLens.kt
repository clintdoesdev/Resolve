package com.novapixelstudios.resolve.design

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.painterResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

private fun FloatArray.color(alpha: Float = 1f) = Color(this[0], this[1], this[2], alpha.coerceIn(0f, 1f))

/**
 * The same glass without the shader, for phones below Android 13 and for pictures the system draws, such as widgets.
 * It has the body, the light and the rim, but it does not bend what is behind it.
 */
internal fun DrawScope.drawFlatLens(lens: Lens, dark: Boolean) {
    val px = density
    val r = lens.r * px
    val c = Offset(lens.x * px, lens.y * px)
    val a = lens[Part.ALPHA].coerceIn(0f, 1f)
    val glow = lens[Part.GLOW]
    val aura = lens[Part.AURA] * glow
    val haze = lens[Part.HAZE]
    val big = ((lens.r - 150f) / 170f).coerceIn(0f, 1f)
    val body = if (dark) Color(.155f, .14f, .165f) else Color(1f, .985f, .98f)

    // outside: a soft shadow and the light it throws
    drawCircle(
        Brush.radialGradient(.72f to Color.Black.copy(alpha = (if (dark) .45f else .13f) * a), 1f to Color.Transparent, center = c + Offset(0f, r * .06f), radius = r * 1.28f),
        r * 1.28f, c + Offset(0f, r * .06f),
    )
    if (aura > .01f) {
        drawCircle(
            Brush.radialGradient(.5f to lens.light.mid.color(.50f * aura * a), .66f to lens.light.mid.color(.18f * aura * a), 1f to Color.Transparent, center = c, radius = r * 2f),
            r * 2f, c,
        )
    }
    // the body, clear enough in the middle to read through when it has to be
    drawCircle(
        Brush.radialGradient(
            0f to body.copy(alpha = (.2f + (haze - .2f) * 1.6f).coerceIn(.12f, .8f) * a), .8f to body.copy(alpha = (.62f + haze * .5f).coerceAtMost(1f) * a), 1f to body.copy(alpha = .94f * a),
            center = c, radius = r,
        ),
        r, c,
    )
    val round = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    clipPath(round) {
        if (glow > .01f && lens[Part.ARC] > .001f) drawLight(
            c + Offset(lens[Part.LIGHT_X] * px, lens[Part.LIGHT_Y] * px), lens[Part.LIGHT_RADIUS] * px, lens[Part.LIGHT_WIDTH] * px,
            lens[Part.FROM], lens[Part.ARC], lens[Part.TAPER], lens.light.soft, lens.light.mid, lens.light.hot, a * glow.coerceAtMost(1f),
        )
    }
    // rim and highlight, lit from the upper left
    val rim = Brush.linearGradient(
        0f to Color.White.copy(alpha = (if (dark) .42f else .9f) * a), .55f to Color.White.copy(alpha = (if (dark) .06f else .3f) * a), 1f to Color.White.copy(alpha = (if (dark) .22f else .7f) * a),
        start = c - Offset(r * .55f, r * .83f), end = c + Offset(r * .55f, r * .83f),
    )
    drawCircle(rim, r - .6f * px, c, style = Stroke(1.2f * px))
    val spot = c - Offset(r * .50f, r * .68f) * .86f
    val spotR = r * (.26f - .17f * big)
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = (.38f - .25f * big) * a), Color.Transparent), spot, spotR), spotR, spot)
}

/** The light as three bands: a hot outer edge, a middle, and a soft inner edge. */
internal fun DrawScope.drawLight(
    c: Offset, radius: Float, width: Float, from: Float, arcOf: Float, taper: Float, soft: FloatArray, mid: FloatArray, hot: FloatArray, alpha: Float,
) {
    val arc = arcOf.coerceIn(0f, 1f)
    val steps = max(24, (120 * arc).toInt())
    val whole = arc > .995f
    // The two ends of a part of a ring are as soft as its inner edge. The ends of a whole ring lie over each other, so there is no seam.
    val end = if (whole || radius <= 0f) 0f else (1 - taper) * minOf(1.5f * width / radius, arc * PI.toFloat() * .8f)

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
    val layers = 14
    for (i in 0 until layers) {
        // Many thin steps from the soft inside to the hot edge look like one blurred light.
        val t = i / (layers - 1f)
        val color = if (t < .55f) mix(soft, mid, t / .55f) else mix(mid, hot, (t - .55f) / .45f)
        drawPath(band(-2.4f + 2.9f * t, .85f, if (whole) .02f else end * (.55f - 1.1f * t)), color.copy(alpha = (alpha * (.05f + .95f * t * t)).coerceIn(0f, 1f)))
    }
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
        })
    }
}

/** The mark: a ring of light in glass. */
@Composable
fun Mark(modifier: Modifier = Modifier) = Image(painterResource(R.drawable.mark), null, modifier)

private fun mix(a: FloatArray, b: FloatArray, t: Float) = Color(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t)
