package com.novapixelstudios.resolve.design

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withRotation
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What one link of a chain is. The shape and the light say the same thing. */
enum class Bead { DONE, REST, TODAY, AHEAD, MISSED, SPARE }

private const val TAU = (2 * PI).toFloat()
private fun FloatArray.argb(alpha: Float = 1f, k: Float = 1f) = Color(this[0] * k, this[1] * k, this[2] * k, alpha.coerceIn(0f, 1f)).toArgb()
private fun degrees(radians: Float) = (radians * 180 / PI).toFloat()

// ---- small chains, for cards, widgets and notifications

/** The colours of a small chain. A link that runs over another one cuts it, so [ground] has to be what lies behind. */
class ChainInk(val ground: Int, val done: Int, val rest: Int, val now: Int, val track: Int, val ink: Int, val quiet: Int) {
    companion object {
        fun of(look: Look, slab: Boolean) = if (slab || look.dark) {
            ChainInk(
                ground = if (slab) 0xFF1B191D.toInt() else 0xFF1A171C.toInt(), done = if (slab) 0xFF8EA53B.toInt() else Look.Dark.lime.toArgb(), rest = 0x4DFFFFFF, now = look.accent.color.toArgb(),
                track = 0x24FFFFFF, ink = 0xFFF6F4F2.toInt(), quiet = if (slab) 0xFFB5AFB7.toInt() else look.ink2.toArgb(),
            )
        } else {
            ChainInk(0xFFFFFFFF.toInt(), look.lime.toArgb(), look.ink3.copy(alpha = .55f).toArgb(), look.ember.toArgb(), look.track.toArgb(), look.ink.toArgb(), look.ink2.toArgb())
        }
    }
}

/** A chain as one line of links. Each one runs over the link before it at the top, and under it below. */
object Links {
    private const val STEP = 1.41f

    fun width(count: Int, r: Float): Float = r * STEP * (count - 1) + 2 * r

    /** [part] is how much of today is done. Sizes are in pixels. */
    fun draw(c: Canvas, x: Float, y: Float, r: Float, beads: List<Bead>, ink: ChainInk, part: Float = 1f, letters: String = "", font: Typeface? = null) {
        val t = r * .27f
        val rr = r - t / 2 - r * .05f
        val step = r * STEP
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val box = RectF()

        fun strokes(bead: Bead, cx: Float, from: Float, sweep: Float) {
            box.set(cx - rr, y - rr, cx + rr, y + rr)
            fun line(color: Int, k: Float) { p.color = color; p.strokeWidth = t * k; c.drawArc(box, from, sweep, false, p) }
            line(ink.ground, 1.6f)
            when (bead) {
                Bead.DONE -> { line(ink.done, 1f); line(0xFFD3E886.toInt(), .62f); line(0xFFFBFFE8.toInt(), .22f) }
                Bead.REST -> line(ink.rest, 1f)
                Bead.SPARE -> { line(0x66FFEDDB, 1f); line(0xCCFFFFFF.toInt(), .26f) }
                Bead.MISSED -> { p.pathEffect = DashPathEffect(floatArrayOf(t * .8f, t * .8f), 0f); line(ink.now, .5f); p.pathEffect = null }
                Bead.TODAY, Bead.AHEAD -> line(ink.track, 1f)
            }
        }

        val a = atan2(sqrt((rr * rr - step * step / 4).coerceAtLeast(0f)), step / 2)
        val e = t * 1.15f / rr
        val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = font; textAlign = Paint.Align.CENTER; textSize = r * .625f }
        beads.forEachIndexed { i, bead ->
            val cx = x + r + i * step
            strokes(bead, cx, 0f, 360f)
            if (bead == Bead.TODAY && part > .005f) {
                p.strokeCap = Paint.Cap.ROUND
                p.color = ink.now
                p.strokeWidth = t
                c.drawArc(box, -90f, 360f * part.coerceAtMost(1f), false, p)
                p.strokeCap = Paint.Cap.BUTT
            }
            // Half way between the two crossings the links touch, so that is where one goes from over to under.
            if (i > 0) strokes(beads[i - 1], cx - step, 0f, degrees(a + e))
            letters.getOrNull(i)?.let {
                val strong = bead == Bead.DONE || bead == Bead.TODAY
                text.fontVariationSettings = "'wght' ${if (strong) 600 else 480}"
                text.color = if (strong) ink.ink else ink.quiet
                c.drawText(it.toString(), cx, y + r * .215f, text)
            }
        }
    }

    fun picture(beads: List<Bead>, r: Float, ink: ChainInk, part: Float = 1f, letters: String = "", font: Typeface? = null): Bitmap =
        createBitmap(width(beads.size, r).toInt() + 2, (2 * r).toInt() + 2).also { draw(Canvas(it), 1f, r + 1, r, beads, ink, part, letters, font) }
}

/** The font for what is drawn by hand. */
fun handFont(context: Context): Typeface? = ResourcesCompat.getFont(context, R.font.google_sans_flex)

@Composable
fun LinkRow(beads: List<Bead>, r: Dp, modifier: Modifier = Modifier, slab: Boolean = false, letters: String = "", part: Float = 1f) {
    val look = LocalLook.current
    val context = LocalContext.current
    val font = remember { if (letters.isEmpty()) null else handFont(context) }
    val ink = remember(look, slab) { ChainInk.of(look, slab) }
    val wide = Links.width(beads.size, r.value).dp
    Spacer(modifier.size(wide, r * 2).drawBehind { drawIntoCanvas { Links.draw(it.nativeCanvas, 0f, size.height / 2, r.toPx(), beads, ink, part, letters, font) } })
}

// ---- big rings of light, for the pages that are mostly one picture

/** One ring on a page. Sizes are in dp. */
data class Hoop(
    val bead: Bead, val x: Float, val y: Float, val r: Float, val alpha: Float = 1f,
    /** How much of it is lit, for today. */
    val arc: Float = 1f, val turn: Float = 0f, val glow: Float = 1f, val light: Light = Light.LIME,
)

/**
 * Rings of light, painted once and then only copied. Blur and gradients are far too slow to do for every ring in every
 * frame, and a copy costs next to nothing.
 */
@Stable
class RingArt(private val dark: Boolean, private val accent: Light, private val scale: Float) {
    private class Art(val body: Bitmap, val glow: Bitmap?)
    private data class Key(val bead: Bead, val arc: Int, val light: Light)

    private val made = LinkedHashMap<Key, Art>()
    private val copy = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val to = RectF()
    private val hole = Path()

    private fun art(h: Hoop): Art {
        val key = Key(h.bead, if (h.bead == Bead.TODAY) (h.arc.coerceIn(0f, 1f) * 60).toInt() else 0, if (h.bead == Bead.DONE) h.light else accent)
        if (made.size > 14) made.remove(made.keys.first())
        return made.getOrPut(key) { paint(key) }
    }

    private fun paint(key: Key): Art {
        val side = ((R + PAD) * 2 * scale).toInt()
        fun sheet(k: Float) = createBitmap((side * k).toInt(), (side * k).toInt()).let { it to Canvas(it).apply { scale(scale * k, scale * k); translate(R + PAD, R + PAD) } }
        val (body, b) = sheet(1f)
        val (light, g) = sheet(.25f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        val t = 17f
        val r = R - t / 2 - 1
        val turn = R * .7f
        fun line(c: Canvas, at: Float, width: Float, color: Int = 0, from: Float = 0f, until: Float = TAU, two: Pair<Int, Int>? = null) {
            p.shader = two?.let { LinearGradient(-turn, -turn, turn, turn, it.first, it.second, Shader.TileMode.CLAMP) }
            p.color = if (two == null) color else -1
            p.strokeWidth = width
            c.drawArc(RectF(-at, -at, at, at), degrees(from), degrees(until - from), false, p)
            p.shader = null
        }
        fun white(alpha: Float) = Color.White.copy(alpha = alpha.coerceAtMost(1f)).toArgb()
        fun plum(alpha: Float) = Color(60, 35, 70, (alpha * 255).toInt()).toArgb()

        fun tube(k: Float = 1f) {
            line(b, r, t, if (dark) white(.075f * k) else plum(.07f * k))
            line(b, r + t / 2 - .6f, 1.2f, if (dark) white(.24f * k) else plum(.20f * k))
            line(b, r - t / 2 + .6f, 1.2f, if (dark) white(.13f * k) else plum(.14f * k))
            line(b, r + t * .16f, t * .13f, white(if (dark) .5f * k else .9f), 3.55f, 4.75f)
        }
        fun lit(l: Light, from: Float = 0f, until: Float = TAU) {
            p.maskFilter = BlurMaskFilter(20f, BlurMaskFilter.Blur.NORMAL)
            line(g, r, t * 1.2f, l.mid.argb(.6f), from, until)
            p.maskFilter = null
            line(b, r, t, from = from, until = until, two = l.hot.argb() to l.hot.argb(k = .74f))
            line(b, r, t * .64f, from = from, until = until, two = l.soft.argb() to l.mid.argb())
            line(b, r, t * .24f, white(.92f), from, until)
            if (until - from > 6) line(b, r + t * .30f, t * .1f, white(.7f), 3.6f, 4.7f)
        }
        line(b, r, t * 1.34f, if (dark) 0x9E09080B.toInt() else 0xCCFFFCFA.toInt())
        when (key.bead) {
            Bead.DONE -> lit(key.light)
            Bead.TODAY -> { tube(); if (key.arc > 0) lit(accent, -TAU / 4, -TAU / 4 + TAU * key.arc / 60) }
            Bead.REST -> { tube(); line(b, r, t * .42f, if (dark) white(.32f) else plum(.30f)) }
            Bead.SPARE -> { tube(1.5f); line(b, r, t * .5f, Light.PEARL.mid.argb(if (dark) .34f else .8f)); line(b, r, t * .16f, white(.75f)) }
            Bead.AHEAD -> tube()
            Bead.MISSED -> { tube(.8f); line(b, r, 1.6f, accent.mid.argb(.85f), .5f, 2.6f); line(b, r, 1.6f, accent.mid.argb(.85f), 3.5f, 5.9f) }
        }
        return Art(body, light.takeIf { key.bead == Bead.DONE || (key.bead == Bead.TODAY && key.arc > 0) })
    }

    private fun copy(c: Canvas, picture: Bitmap, h: Hoop, px: Float, alpha: Float) {
        val half = (R + PAD) * h.r / R * px
        copy.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        val x = h.x * px
        val y = h.y * px
        to.set(x - half, y - half, x + half, y + half)
        if (h.turn == 0f) c.drawBitmap(picture, null, to, copy) else c.withRotation(degrees(h.turn), x, y) { drawBitmap(picture, null, to, copy) }
    }

    /** Draws rings that hold each other: each runs over the one before it on one side, and under it on the other. */
    fun weave(c: Canvas, hoops: List<Hoop>, px: Float, closed: Boolean = false) {
        val list = hoops.filter { it.alpha > .02f && it.r > 1 }
        if (dark) for (h in list) art(h).glow?.let { copy(c, it, h, px, h.alpha * h.glow) }
        for ((i, h) in list.withIndex()) {
            copy(c, art(h).body, h, px, h.alpha)
            if (i > 0) over(c, list[i - 1], h, px)
        }
        if (closed && list.size > 2) over(c, list.last(), list.first(), px)
    }

    /**
     * Draws a bit of [a] again on top of [b], where the two cross. It fades out towards its edge, because half way between
     * the two crossings the rings touch, and a hard edge would show there.
     */
    private fun over(c: Canvas, a: Hoop, b: Hoop, px: Float) {
        if (b.r < 4) return
        val ra = a.r * .85f
        val rb = b.r * .85f
        val dx = b.x - a.x
        val dy = b.y - a.y
        val d = hypot(dx, dy)
        if (d >= ra + rb || d < 1) return
        val m = (ra * ra - rb * rb + d * d) / (2 * d)
        val h = sqrt((ra * ra - m * m).coerceAtLeast(0f))
        val x = (a.x + dx / d * m - dy / d * h) * px
        val y = (a.y + dy / d * m + dx / d * h) * px
        val steps = if (b.r < 14) 1 else 5
        for (i in 0 until steps) {
            hole.rewind()
            hole.addCircle(x, y, min(a.r, b.r) * (if (steps == 1) .36f else .46f - .045f * i) * px, Path.Direction.CW)
            c.withClip(hole) { copy(this, art(a).body, a, px, a.alpha * if (i == steps - 1) 1f else .34f) }
        }
    }

    /** [count] rings that close into a circle. [lit] is how many of them are on, and may be part of one. */
    fun bracelet(c: Canvas, x: Float, y: Float, radius: Float, count: Int, px: Float, lit: Float = count.toFloat(), turn: Float = 0f, light: Light = Light.LIME) {
        val r = linkRadius(count, radius)
        weave(
            c,
            List(count) { i ->
                val a = turn - TAU / 4 + i * TAU / count
                val on = (lit - i).coerceIn(0f, 1f)
                Hoop(
                    if (on > 0) Bead.DONE else Bead.AHEAD, x + radius * cos(a), y + radius * sin(a), r * (if (on > 0 && on < 1) 1 + .35f * sin(on * PI.toFloat()) else 1f),
                    glow = if (count > 40) .55f else 1f, light = light,
                )
            },
            px, closed = true,
        )
    }

    companion object {
        private const val R = 60f
        private const val PAD = 44f

        /** How big a ring is for every step to the next one, halved. */
        const val LINK = 1.42f

        /** How big the rings of a circle of them have to be to hold each other. */
        fun linkRadius(count: Int, radius: Float): Float = radius * sin(PI.toFloat() / count) * LINK
    }
}

@Composable
fun rememberRingArt(): RingArt {
    val look = LocalLook.current
    val density = LocalDensity.current.density
    return remember(look, density) { RingArt(look.dark, look.accent.light, density.coerceIn(1.5f, 3f)) }
}

fun DrawScope.weave(art: RingArt, hoops: List<Hoop>, closed: Boolean = false) = drawIntoCanvas { art.weave(it.nativeCanvas, hoops, density, closed) }
