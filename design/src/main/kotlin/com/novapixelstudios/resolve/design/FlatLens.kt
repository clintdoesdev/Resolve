package com.novapixelstudios.resolve.design

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
    // the body, clearer in the middle
    drawCircle(
        Brush.radialGradient(
            0f to body.copy(alpha = (.45f + haze * .55f) * a), .8f to body.copy(alpha = (.62f + haze * .5f).coerceAtMost(1f) * a), 1f to body.copy(alpha = .94f * a),
            center = c, radius = r,
        ),
        r, c,
    )
    val round = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    clipPath(round) {
        if (glow > .01f && lens[Part.ARC] > .001f) drawLight(lens, c + Offset(lens[Part.LIGHT_X] * px, lens[Part.LIGHT_Y] * px), px, a * glow.coerceAtMost(1f))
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
private fun DrawScope.drawLight(lens: Lens, c: Offset, px: Float, alpha: Float) {
    val radius = lens[Part.LIGHT_RADIUS] * px
    val width = lens[Part.LIGHT_WIDTH] * px
    val taper = lens[Part.TAPER]
    val arc = lens[Part.ARC].coerceAtMost(1f)
    val steps = max(24, (120 * arc).toInt())

    fun band(inner: Float, outer: Float): Path = Path().apply {
        fun point(i: Int, at: Float): Offset {
            val g = i / steps.toFloat()
            val angle = lens[Part.FROM] + g * arc * 2 * PI.toFloat()
            val w = width * (1 - taper + taper * (.08f + .92f * sin(PI.toFloat() * g).coerceAtLeast(0f).pow(.85f)))
            val at1 = radius + at * w
            return Offset(c.x + cos(angle) * at1, c.y + sin(angle) * at1)
        }
        for (i in 0..steps) point(i, outer).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
        for (i in steps downTo 0) point(i, inner).let { lineTo(it.x, it.y) }
        close()
    }
    val layers = 7
    for (i in 0 until layers) {
        // Many thin steps from the soft inside to the hot edge look like one blurred light.
        val t = i / (layers - 1f)
        val color = if (t < .55f) mix(lens.light.soft, lens.light.mid, t / .55f) else mix(lens.light.mid, lens.light.hot, (t - .55f) / .45f)
        drawPath(band(-2.4f + 2.35f * t, .85f), color.copy(alpha = (alpha * (.10f + .90f * t * t)).coerceIn(0f, 1f)))
    }
}

private fun mix(a: FloatArray, b: FloatArray, t: Float) = Color(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t)
