package com.novapixelstudios.resolve.design

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.channels.Channel

private class Ball(val id: Long, val r: Float, val tint: Color, val icon: Int) {
    var x = 0f
    var y = 0f
    var vx = 0f
    var vy = 0f
    var scale = .6f
    var alpha = 1f
    var inside = false
    var out = false
}

/**
 * Balls that lie in the glass: the goals of a year, or coins. They fall in from above, roll, push each other away, and can
 * be thrown out again.
 *
 * [onKnock] is called when one hits the glass, with how hard, from 0 to 1.
 */
@Stable
class Bowl(private val calm: Boolean = false, private val onKnock: (Float) -> Unit = {}) {
    private var balls = listOf<Ball>()
    private val random = Random(5)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var frame by mutableIntStateOf(0)
    private var quiet = 0f

    /** The glass they lie in, in dp. */
    private var x = 0f
    private var y = 0f
    private var r = 0f

    /** A finger in the glass pulls them along. */
    var finger: Offset? = null
        set(value) { field = value; stir() }

    private fun stir() { quiet = 0f; wake.trySend(Unit) }

    fun place(x: Float, y: Float, r: Float) { if (x != this.x || y != this.y || r != this.r) { this.x = x; this.y = y; this.r = r; stir() } }

    /** Lets one fall in. [size] is a part of the radius of the glass. */
    fun drop(id: Long, icon: Int, size: Float, tint: Color = TINTS[icon % TINTS.size]) {
        if (balls.any { it.id == id && !it.out }) return
        val ball = Ball(id, r * size, tint, icon)
        if (calm) {
            // Without movement they lie next to each other at the bottom.
            val n = balls.count { !it.out }
            ball.x = x + (n - 1) * ball.r * 1.1f
            ball.y = y + r * .84f - ball.r - abs(n - 1) * ball.r * .3f
            ball.scale = 1f
            ball.inside = true
        } else {
            ball.x = x + (random.nextFloat() - .5f) * 28
            ball.y = y - r - 40
            ball.vx = (random.nextFloat() - .5f) * 60
            ball.vy = 120f
        }
        balls = balls + ball
        stir()
    }

    fun takeOut(id: Long) {
        if (calm) balls = balls.filterNot { it.id == id }
        balls.filter { it.id == id }.forEach { it.out = true; it.vy = -260f }
        stir()
    }

    fun emptyOut() { balls.forEach { it.out = true; it.vy = -200 - random.nextFloat() * 160; it.vx += (random.nextFloat() - .5f) * 200 }; if (calm) balls = emptyList(); stir() }
    fun has(id: Long) = balls.any { it.id == id && !it.out }

    suspend fun run() {
        while (true) {
            if (balls.isEmpty() || quiet > 1.2f) { frame++; wake.receive() }
            var last = withFrameNanos { it }
            while (balls.isNotEmpty() && quiet <= 1.2f) withFrameNanos { now ->
                step(min(.033f, (now - last) / 1e9f))
                last = now
                frame++
            }
        }
    }

    internal fun step(dt: Float) {
        var fastest = 0f
        val wall = r * .84f
        val h = dt / 3
        repeat(3) {
            for (b in balls) {
                b.scale += (1 - b.scale) * min(1f, h * 9)
                if (b.out) {
                    b.vy -= 1500 * h
                    b.alpha -= h * 1.3f
                    b.x += b.vx * h
                    b.y += b.vy * h
                    continue
                }
                b.vy += 950 * h
                finger?.let { f -> if (hypot(f.x - x, f.y - y) < r) { b.vx += (f.x - b.x) * 14 * h; b.vy += (f.y - b.y) * 14 * h } }
                b.vx *= 1 - .9f * h
                b.vy *= 1 - .5f * h
                b.x += b.vx * h
                b.y += b.vy * h
                val dx = b.x - x
                val dy = b.y - y
                val d = hypot(dx, dy).coerceAtLeast(.01f)
                val limit = wall - b.r * b.scale
                if (d > limit && (b.inside || dy > -wall * .2f || d < wall + 6)) {
                    b.inside = true
                    val nx = dx / d
                    val ny = dy / d
                    val v = b.vx * nx + b.vy * ny
                    b.x = x + nx * limit
                    b.y = y + ny * limit
                    if (v > 0) {
                        if (v > 160) onKnock(min(1f, v / 900))
                        b.vx -= 1.32f * v * nx
                        b.vy -= 1.32f * v * ny
                    }
                } else if (d < limit) {
                    b.inside = true
                }
            }
            for (i in balls.indices) for (j in i + 1 until balls.size) {
                val a = balls[i]
                val b = balls[j]
                if (a.out || b.out) continue
                val dx = b.x - a.x
                val dy = b.y - a.y
                val d = hypot(dx, dy).coerceAtLeast(.01f)
                val over = a.r * a.scale + b.r * b.scale - d
                if (over <= 0) continue
                val nx = dx / d
                val ny = dy / d
                val v = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny
                a.x -= nx * over * .5f; a.y -= ny * over * .5f
                b.x += nx * over * .5f; b.y += ny * over * .5f
                if (v < 0) {
                    val q = v * .62f
                    a.vx += nx * q; a.vy += ny * q
                    b.vx -= nx * q; b.vy -= ny * q
                }
            }
        }
        for (b in balls) fastest = max(fastest, hypot(b.vx, b.vy))
        quiet = if (fastest < 14 && finger == null && balls.all { it.scale > .98f && !it.out }) quiet + dt else 0f
        if (balls.any { it.alpha <= 0 }) balls = balls.filter { it.alpha > 0 }
    }

    internal fun draw(scope: DrawScope, icons: List<VectorPainter>, dark: Boolean, coin: Boolean) {
        frame
        for (b in balls) scope.marble(b.x, b.y, b.r * b.scale, b.tint, dark, if (coin) null else icons[b.icon % icons.size], b.alpha)
    }

    companion object {
        /** Gold, for money. */
        val COIN = Color(1f, .74f, .26f)
    }
}

/** Draws a [Bowl] over the page. It goes on top of the glass, so the balls stay round. */
@Composable
fun BowlLayer(bowl: Bowl, modifier: Modifier = Modifier, icons: List<ImageVector> = Icons.everyday) {
    val dark = LocalLook.current.dark
    val painters = icons.map { rememberVectorPainter(it) }
    LaunchedEffect(bowl) { bowl.run() }
    Spacer(modifier.fillMaxSize().drawBehind { bowl.draw(this, painters, dark, icons.isEmpty()) })
}
