package com.novapixelstudios.resolve.design

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private class Marble(var x: Float, var y: Float, var vx: Float, var vy: Float, val r: Float, val icon: Int, val tint: Color) {
    var homeX = x
    var homeY = y
    var scale = .1f
    var gone = false
}

/** Small glass marbles, one for each thing a day can hold. They float, push each other away, and can be taken in by the lens. */
class Marbles(private val calm: Boolean = false) {
    private var list = listOf<Marble>()
    private var takeIn = false
    private var random = Random(11)
    /** True while something moves. For people who asked for less movement they just lie there. */
    internal val any: Boolean get() = list.isNotEmpty() && (takeIn || !calm)

    fun clear() { list = emptyList(); takeIn = false }

    /** Lets [count] of them out of the lens. Call it once per marble with a short wait between. */
    fun letOut(driver: LensDriver, index: Int) {
        val lens = driver.lens
        val angle = random.nextFloat() * 6.28f
        val far = sqrt(random.nextFloat())
        list = list + Marble(
            x = lens.x + (random.nextFloat() - .5f) * 12, y = lens.y - 6,
            vx = (random.nextFloat() - .5f) * 190, vy = -230 - random.nextFloat() * 170,
            r = 10 + random.nextFloat().pow(1.5f) * 24, icon = index, tint = TINTS[index % TINTS.size],
        ).apply {
            homeX = driver.width / 2 + cos(angle) * far * driver.width * .45f
            homeY = driver.height * .155f + sin(angle) * far * driver.height * .125f
            if (calm) { x = homeX; y = homeY; scale = 1f }
        }
        driver.shake(.012f)
    }

    /** Puts [count] of them around the lens and pulls them in, the way signing takes in the day. */
    fun gather(driver: LensDriver, count: Int, y: Float) {
        takeIn = true
        val out = driver.width * .62f
        list = List(count.coerceAtMost(9)) { i ->
            val a = -1.5708f + i / count.toFloat() * 6.283f
            Marble(
                x = driver.width / 2 + cos(a) * out, y = y + sin(a) * out,
                vx = cos(a + 1.6f) * 260, vy = sin(a + 1.6f) * 260, r = 21f, icon = i, tint = TINTS[i % TINTS.size],
            ).apply { scale = .2f }
        }
        driver.shake(.02f)
    }

    fun floatAway() = list.forEach { it.homeY = -80f }

    internal fun step(dt: Float, driver: LensDriver) {
        val lens = driver.lens
        for (m in list) {
            m.scale += (1 - m.scale) * min(1f, dt * 4.5f)
            var ax: Float
            var ay: Float
            if (takeIn) {
                val dx = lens.x - m.x
                val dy = lens.y - m.y
                val d = hypot(dx, dy).coerceAtLeast(1f)
                ax = dx / d * 2600 - m.vx * 4
                ay = dy / d * 2600 - m.vy * 4
                if (d < lens.r * .72f) {
                    m.gone = true
                    lens.wobble = min(.06f, lens.wobble + .016f)
                }
            } else {
                ax = (m.homeX - m.x) * 5 - m.vx * 1.7f
                ay = (m.homeY - m.y) * 5 - m.vy * 1.7f + sin(lens.time * 1.1f + m.homeX) * 9
            }
            m.vx += ax * dt
            m.vy += ay * dt
            m.x += m.vx * dt
            m.y += m.vy * dt
        }
        if (!takeIn) for (i in list.indices) for (j in i + 1 until list.size) {
            val a = list[i]
            val b = list[j]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val d = hypot(dx, dy).coerceAtLeast(1f)
            val over = a.r * a.scale + b.r * b.scale + 1.5f - d
            if (over > 0) {
                val k = over / d * .5f
                val ma = b.r / (a.r + b.r) * 2
                a.x -= dx * k * ma; a.y -= dy * k * ma
                b.x += dx * k * (2 - ma); b.y += dy * k * (2 - ma)
            }
        }
        if (list.any { it.gone }) list = list.filterNot { it.gone }
    }

    internal fun draw(scope: DrawScope, icons: List<VectorPainter>, dark: Boolean) {
        for (m in list) scope.marble(m.x, m.y, m.r * m.scale, m.tint, dark, icons[m.icon % icons.size].takeIf { m.r > 11 }, iconAlpha = min(1f, (m.r - 9) / 4))
    }
}

/** The colours of the marbles, in the order they are handed out. */
internal val TINTS = listOf(
    Color(1f, .39f, .13f), Color(.17f, .15f, .18f), Color(.95f, .92f, .89f), Color(.70f, .60f, .95f),
    Color(1f, .68f, .40f), Color(.17f, .15f, .18f), Color(.42f, .24f, .36f),
)

private fun Color.times(k: Float) = Color(min(1f, red * k), min(1f, green * k), min(1f, blue * k), max(alpha, 0f))

/** One ball of glass, with a small picture in it. Sizes are in dp. */
internal fun DrawScope.marble(x: Float, y: Float, radius: Float, tint: Color, dark: Boolean, icon: VectorPainter? = null, alpha: Float = 1f, iconAlpha: Float = 1f, picture: DrawScope.(Offset, Float) -> Unit = { _, _ -> }) {
    val r = radius * density
    if (r < 1 || alpha <= .01f) return
    val c = Offset(x * density, y * density)
    val toward = Offset(.567f, .824f) * r
    drawCircle(Brush.radialGradient(.6f to Color.Black.copy(alpha = if (dark) .34f else .13f), 1f to Color.Transparent, center = c + Offset(0f, r * .16f), radius = r * 1.4f), r * 1.4f, c + Offset(0f, r * .16f), alpha = alpha)
    drawCircle(Brush.linearGradient(listOf(tint.times(if (dark) .42f else .92f), tint.times(if (dark) .92f else 1f)), c - toward, c + toward), r, c, alpha = alpha)
    drawCircle(Brush.radialGradient(.62f to Color.Transparent, 1f to Color.White.copy(alpha = .20f), center = c, radius = r), r, c, alpha = alpha)
    drawCircle(
        Brush.linearGradient(0f to Color.White.copy(alpha = .55f), .6f to Color.White.copy(alpha = .05f), 1f to tint.copy(alpha = .8f), start = c - toward, end = c + toward),
        r - .5f * density, c, alpha = alpha, style = Stroke(1f * density),
    )
    if (icon != null) {
        val side = r * 1.12f
        val ink = if (tint.luminance() > .55f) Color(0xFF120F14) else Color.White
        translate(c.x - side / 2, c.y - side / 2) { with(icon) { draw(Size(side, side), alpha = iconAlpha * alpha * .92f, colorFilter = ColorFilter.tint(ink)) } }
    }
    picture(c, r)
    val spot = c - Offset(.46f, .62f) * r * .8f
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .6f), Color.Transparent), spot, r * .34f), r * .34f, spot, alpha = alpha)
}

@Composable
fun MarbleLayer(driver: LensDriver, modifier: Modifier = Modifier) {
    val dark = LocalLook.current.dark
    val icons = Icons.everyday.map { rememberVectorPainter(it) }
    val marbles = remember(driver) { driver.marbles }
    Spacer(modifier.fillMaxSize().drawBehind { driver.lens.watch(); marbles.draw(this, icons, dark) })
}
