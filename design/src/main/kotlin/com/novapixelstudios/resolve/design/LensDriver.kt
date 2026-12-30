package com.novapixelstudios.resolve.design

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay

internal fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
internal fun clamp(x: Float, a: Float = 0f, b: Float = 1f) = x.coerceIn(a, b)
internal fun ease(t: Float) = t * t * (3 - 2 * t)

/** One number on a spring. */
private class Spring(var at: Float) {
    var to = at
    var speed = 0f
    var stiffness = 130f
    var damping = 18f
    val still: Boolean get() = abs(to - at) < .05f && abs(speed) < .5f

    fun jump(value: Float) { at = value; to = value; speed = 0f }

    fun step(dt: Float) {
        val n = ceil(dt / .008f).toInt().coerceAtLeast(1)
        val h = dt / n
        repeat(n) {
            speed += (stiffness * (to - at) - damping * speed) * h
            at += speed * h
        }
        if (still) jump(to)
    }
}

/** Where a pull ended. */
enum class Pull { LET_GO, FELL_BACK, TAPPED }

/**
 * Moves the glass.
 *
 * The lens itself sits on springs, so it can be grabbed at any moment and never jumps. Its light is eased. Only a closing
 * ring runs on a fixed time, because it has to land together with a sound. The loop sleeps when nothing moves.
 *
 * [onSlow] is called once when the phone can not keep up, so the screen can switch to the glass that costs less.
 */
@Stable
class LensDriver(private val calm: Boolean = false, private val onSlow: () -> Unit = {}) {
    val lens = Lens()
    val marbles = Marbles(calm)

    /** The light for what needs you now. It follows the quarter. */
    var accent: Light = Light.EMBER
        set(value) {
            if (lens.light == field) light(value)
            field = value
        }

    /** The screen in dp, and how much of the bottom the system keeps for its own gesture. */
    var width = 390f; private set
    var height = 844f; private set
    var bottom = 0f; private set

    /** How far the glass is pulled up. 0 at rest, 0.42 is enough to let go. */
    var pulled by mutableFloatStateOf(0f); private set

    /** Once it is let go: how far the page under it is on its way out, from 0 to 1. */
    var gone by mutableFloatStateOf(0f); private set
    private var leaving = false

    private val sx = Spring(195f)
    private val sy = Spring(1200f)
    private val sr = Spring(328f)
    private class Soft(var to: Float, var speed: Float)
    private val soft = HashMap<Part, Soft>()
    private var ring: Ring? = null
    private var band = false
    private var bandWidth = 1f
    private var beat = false
    private var beatTime = 0f
    private var held = false
    private var lit = false
    private var changing = false
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var pace: Pace? = Pace()
    private var crawls = false

    private class Ring(val seconds: Float, val from: Float, val to: Float) { var t = 0f }

    fun resize(width: Float, height: Float, bottom: Float) {
        if (width == this.width && height == this.height && bottom == this.bottom) return
        // Also when it is not there yet: the size of the system's own bar is only known after the first frame.
        val atDome = !held && sr.to > 250f
        this.width = width
        this.height = height
        this.bottom = bottom
        if (atDome) toDome(if (lit) 1.16f else 1f)
        wake()
    }

    // ---- the loop

    private fun wake() { wake.trySend(Unit) }
    internal val busy: Boolean
        get() = held || leaving || ring != null || changing || soft.isNotEmpty() || marbles.any ||
            (lens.visible && (!sx.still || !sy.still || !sr.still || lens.wobble > .0008f || beat))

    suspend fun run() {
        while (true) {
            if (!busy) wake.receive()
            var last = withFrameNanos { it }
            while (busy) {
                withFrameNanos { now ->
                    if (lens.visible) pace?.takeIf { it.tooSlow(now - last) }?.let {
                        crawls = it.crawls
                        pace = null
                        onSlow()
                    }
                    step((now - last) / 1e9f)
                    last = now
                }
                // The beat has no end. A phone that nearly stands still would do nothing else any more, not even feel a finger.
                if (crawls && beat && !held) delay(250)
            }
        }
    }

    /** One frame, [passed] seconds after the last one. */
    internal fun step(passed: Float) {
        // A slow phone shows fewer pictures of the same movement, and is not slower at it. After a long pause nothing jumps ahead.
        val dt = min(.25f, passed)
        lens.time += dt
        if (!held) {
            for (s in arrayOf(sx, sy, sr)) s.step(dt)
            lens.vx = sx.speed
            lens.vy = sy.speed
            lens.x = sx.at
            lens.y = sy.at
            lens.r = max(1f, sr.at)
        }
        // The band follows the glass, so nothing else may ease the light. It would never arrive, and the loop would never sleep.
        if (band) BAND.forEach(soft::remove)
        val done = mutableListOf<Part>()
        for ((part, s) in soft) {
            val next = lens[part] + (s.to - lens[part]) * min(1f, dt * s.speed)
            lens[part] = if (abs(s.to - next) < .0008f * max(1f, abs(s.to))) s.to.also { done += part } else next
        }
        done.forEach(soft::remove)
        ring?.let {
            // The sound does not wait for a slow phone, so neither does the ring.
            it.t = min(1f, it.t + passed / it.seconds)
            lens[Part.ARC] = mix(it.from, it.to, ease(it.t))
            if (it.t >= 1f) ring = null
        }
        if (changing) changing = !lens.blend(min(1f, dt * 9))
        if (leaving) {
            gone = if (calm) 1f else min(1f, gone + dt / LEAVE)
            leaving = gone < 1f
        }
        if (band) lens.bandInside(bandWidth)
        if (beat && !held) {
            beatTime += dt
            val p = max(0f, sin(beatTime * 2 * PI.toFloat())).let { it * it }
            lens[Part.GLOW] += (.30f + .70f * p - lens[Part.GLOW]) * min(1f, dt * 14)
            lens.wobble = max(lens.wobble, .006f * p)
        }
        lens.wobble *= exp(-dt * 3.2f)
        if (marbles.any) ceil(dt / .04f).toInt().coerceAtLeast(1).let { n -> repeat(n) { marbles.step(dt / n, this) } }
        lens.redraw()
    }

    // ---- telling it what to do

    /** Moves the lens there on its springs. */
    fun go(x: Float = sx.to, y: Float = sy.to, r: Float = sr.to) {
        sx.to = x; sy.to = y; sr.to = r
        if (calm) { sx.jump(x); sy.jump(y); sr.jump(r) }
        wake()
    }

    fun jump(x: Float, y: Float, r: Float) {
        sx.jump(x); sy.jump(y); sr.jump(r)
        lens.x = x; lens.y = y; lens.r = r
        lens.vx = 0f; lens.vy = 0f
        wake()
    }

    fun ease(part: Part, to: Float, speed: Float = 7f) {
        if (part == Part.ARC) ring = null
        soft[part] = Soft(to, if (calm) 1000f else speed)
        wake()
    }

    fun set(part: Part, to: Float) {
        soft.remove(part)
        if (part == Part.ARC) ring = null
        lens[part] = to
        lens.redraw()
    }

    fun feel(stiffness: Float, damping: Float) = arrayOf(sx, sy, sr).forEach { it.stiffness = stiffness; it.damping = damping }

    fun shake(by: Float) {
        if (calm) return
        lens.wobble = max(lens.wobble, by)
        wake()
    }

    /** Changes the light. The colours blend, unless there is no glass to see. */
    fun light(light: Light) {
        if (light == lens.light) return
        lens.light = light
        changing = !lens.blend(if (calm || lens[Part.ALPHA] < .1f) 1f else 0f)
        lens.redraw()
        wake()
    }

    /** Closes the ring in exactly [ms], so it lands with a sound. */
    fun closeRing(ms: Int, from: Float = 0f, to: Float = 1f) {
        soft.remove(Part.ARC)
        lens[Part.ARC] = from
        ring = Ring(if (calm) .001f else ms / 1000f, from, to)
        wake()
    }

    private fun clear() {
        band = false
        beat = false
        ring = null
        bandWidth = 1f
        if (lens[Part.BEND] < 1f) ease(Part.BEND, 1f, 5f)
    }

    // ---- the places it rests

    private val domeTop: Float get() = height - 172 - bottom
    private val domeR: Float get() = max(width * .84f, 320f)
    private fun crescent(part: Float) = LIT - part * PI.toFloat()

    private fun domeLight(k: Float, y: Float) = listOf(
        Part.LIGHT_X to 0f, Part.LIGHT_Y to domeTop + 96 - y, Part.LIGHT_RADIUS to 82 * k, Part.LIGHT_WIDTH to 20 * k,
        Part.FROM to crescent(.36f), Part.ARC to .36f, Part.TAPER to 1f,
    )

    private fun toDome(k: Float) {
        go(width / 2, domeTop + domeR, domeR)
        domeLight(k, domeTop + domeR).forEach { (part, v) -> ease(part, v, 8f) }
    }

    /** How far the glass is under its place at the bottom of the screen, in dp. A layer that reads it moves with the glass. */
    val sunk: Float get() { lens.watch(); return lens.y - lens.r - domeTop }

    /** Waits at the bottom of the screen. */
    fun waitBelow() {
        clear()
        light(accent)
        feel(130f, 18f)
        if (lens[Part.ALPHA] < .1f) {
            jump(width / 2, domeTop + domeR + 190, domeR)
            domeLight(1f, domeTop + domeR).forEach { (part, v) -> set(part, v) }
            set(Part.HAZE, .55f)
            set(Part.GLOW, 0f)
        }
        lit = false
        toDome(1f)
        ease(Part.ALPHA, 1f, 20f); ease(Part.HAZE, .55f); ease(Part.GLOW, 0f); ease(Part.AURA, 0f)
    }

    /** Waits at the bottom and beats like an alarm, once a second, until it is pulled. */
    fun alarm() {
        waitBelow()
        lit = true
        beat = true
        beatTime = 0f
        domeLight(1.16f, domeTop + domeR).forEach { (part, v) -> set(part, v) }
        soft.remove(Part.GLOW)
        ease(Part.HAZE, .5f); ease(Part.AURA, 1.1f)
    }

    /** Holds the timer: a ring with [left] of it still lit, around the clock at [y]. */
    fun timer(y: Float, left: Float, from: Triple<Float, Float, Float>? = null) {
        clear()
        light(accent)
        feel(110f, 16f)
        val r = min(width * .37f, height * .2f)
        if (lens[Part.ALPHA] < .1f) {
            if (from != null) jump(from.first, from.second, from.third) else jump(width / 2, y, r * .5f)
            set(Part.GLOW, 0f)
            set(Part.HAZE, .4f)
        }
        // After a long pull the light is a band already. It only has to close, and nothing flickers.
        val closes = lens[Part.ALPHA] > .5f && lens[Part.TAPER] < .35f && lens[Part.GLOW] > .5f
        band = true
        set(Part.TAPER, 0f)
        if (!closes) set(Part.ARC, 0f)
        go(width / 2, y, r)
        ease(Part.ALPHA, 1f, 9f); ease(Part.HAZE, .42f, 6f); ease(Part.AURA, 1f, 6f)
        ease(Part.GLOW, 1f, 3.2f); ease(Part.ARC, left, 3.2f)
    }

    val timerRadius: Float get() = min(width * .37f, height * .2f)

    /** Time passes. The ring eases from one call to the next, so it never ticks. */
    fun timeLeft(left: Float) {
        if (soft[Part.ARC]?.let { abs(it.to - left) > .02f } == true) return
        // From about ten minutes on it moves less than two dp a second. Easing that would keep the glass awake for something nobody sees.
        val far = abs(left - lens[Part.ARC])
        if (far >= NEAR || Part.ARC in soft) ease(Part.ARC, left, 6f) else if (far > NEAR / 8) set(Part.ARC, left)
    }

    fun pause(paused: Boolean) {
        bandWidth = if (paused) .55f else 1f
        ease(Part.AURA, if (paused) .15f else 1f, 6f)
        ease(Part.GLOW, if (paused) .45f else 1f, 6f)
        shake(.01f)
    }

    /** The ring closes and turns lime. */
    fun finish() {
        band = true
        light(Light.LIME)
        ease(Part.ARC, 1f, 5f)
        shake(.05f)
    }

    /**
     * Comes to a page that is built around it: from where it was, or up from a little below. Its light is a band inside the
     * rim, [arc] of it lit. With [sweep] the band fills up on the way.
     */
    fun come(
        y: Float, r: Float, light: Light = accent, arc: Float = 1f, glow: Float = 1f, aura: Float = .8f, haze: Float = .42f, x: Float = width / 2, sweep: Boolean = false,
    ) {
        clear()
        light(light)
        feel(115f, 17f)
        if (lens[Part.ALPHA] < .1f) {
            jump(x, y + 70, r * .7f)
            set(Part.GLOW, 0f); set(Part.AURA, 0f); set(Part.HAZE, haze)
        }
        band = true
        set(Part.TAPER, 0f)
        set(Part.ARC, if (sweep) 0f else arc)
        go(x, y, r)
        if (sweep) ease(Part.ARC, arc, 2.6f)
        ease(Part.ALPHA, 1f, 7f); ease(Part.HAZE, haze); ease(Part.GLOW, glow); ease(Part.AURA, aura)
    }

    /** After a full pull: it goes on to [y] as a round glass with a band of light, [arc] of it lit. */
    fun become(y: Float, r: Float, light: Light = accent, arc: Float = 1f, glow: Float = 1f, aura: Float = .8f, haze: Float = .42f, speed: Float = 6f, x: Float = width / 2) {
        clear()
        light(light)
        feel(90f, 13f)
        go(x, y, r)
        ease(Part.LIGHT_X, 0f, 8f); ease(Part.LIGHT_Y, 0f, 8f); ease(Part.LIGHT_RADIUS, r * .835f, 8f); ease(Part.LIGHT_WIDTH, r * .078f, 8f)
        ease(Part.TAPER, 0f, 8f)
        set(Part.FROM, Lens.TOP)
        ease(Part.ARC, arc, 5f)
        ease(Part.ALPHA, 1f, 9f); ease(Part.HAZE, haze, speed); ease(Part.GLOW, glow, speed); ease(Part.AURA, aura, speed)
    }

    /** Rises from below with an empty ring. The caller closes it with [closeRing]. */
    fun riseTo(y: Float, r: Float, light: Light, x: Float = width / 2) {
        clear()
        light(light)
        feel(90f, 14f)
        if (lens[Part.ALPHA] < .1f) jump(x, height + 160, 60f)
        band = true
        set(Part.TAPER, 0f); set(Part.ARC, 0f); set(Part.GLOW, 0f)
        go(x, y, r)
        ease(Part.ALPHA, 1f, 9f); ease(Part.HAZE, .4f); ease(Part.AURA, .9f); ease(Part.GLOW, .8f, 2.4f)
    }

    /** Its light goes out where it is, for a page that is about to light it in its own way. False when it is not on the screen. */
    fun goOut(): Boolean {
        if (lens[Part.ALPHA] < .1f) return false
        beat = false
        ring = null
        ease(Part.GLOW, 0f, 18f)
        return true
    }

    /** After a pull: it flies on to [y] and its light goes out on the way. The caller closes a new ring with [closeRing]. */
    fun swallow(y: Float, r: Float) {
        if (lens[Part.ALPHA] < .1f) return riseTo(y, r, accent)
        clear()
        feel(110f, 15f)
        band = true
        set(Part.TAPER, 0f)
        go(width / 2, y, r)
        ease(Part.ALPHA, 1f, 9f); ease(Part.HAZE, .4f); ease(Part.AURA, .9f); ease(Part.GLOW, 0f, 18f)
    }

    /** A flash when something lands. */
    fun flare() {
        shake(.055f)
        ease(Part.GLOW, 1f, 9f)
        lens[Part.AURA] = 1.5f
        ease(Part.AURA, .8f, 1.6f)
    }

    /** Lies on a word so it can be read through the glass. */
    fun read(y: Float, r: Float = min(width * .47f, 196f)) {
        clear()
        feel(95f, 15f)
        go(width / 2, y, r)
        ease(Part.ALPHA, 1f, 9f); ease(Part.HAZE, .30f, 5f); ease(Part.GLOW, 0f, 5f); ease(Part.AURA, 0f, 5f)
        ease(Part.BEND, 0f, 9f)
    }

    fun settle(x: Float, y: Float, r: Float) {
        feel(120f, 16f)
        go(x, y, r)
        ease(Part.HAZE, .5f)
        ease(Part.BEND, 1f)
    }

    /** Shrinks into something on the next page, then goes. */
    fun into(x: Float, y: Float, r: Float) {
        clear()
        feel(150f, 22f)
        go(x, y, r)
        ease(Part.GLOW, .5f); ease(Part.AURA, 0f)
    }

    fun hide() {
        clear()
        ease(Part.ALPHA, 0f, 9f); ease(Part.GLOW, 0f, 9f)
        marbles.clear()
    }

    // ---- being pulled

    private var startX = 0f
    private var startY = 0f

    fun grab(x: Float, y: Float) {
        held = true
        startX = x; startY = y
        soft.clear()
        ring = null
        shake(.02f)
        pullTo(x, y, 0f, 0f)
        wake()
    }

    /** Follows the finger. Speeds are in dp a second. */
    fun pullTo(x: Float, y: Float, vx: Float, vy: Float) {
        val reach = max(170f, height * .30f)
        val up = startY - y
        val p = clamp(up / reach, -.12f, 1.25f)
        pulled = p
        val e = ease(clamp(p))
        val r = mix(domeR, min(width * .34f, 136f), e)
        val top = domeTop - (if (p < 0) up * .25f else up) - 10 * clamp(p * 6)
        lens.r = r
        lens.y = top + r
        lens.x = width / 2 + (x - startX) * .30f * clamp(p * 1.4f)
        lens.vx = vx * .5f
        lens.vy = vy * .6f
        val round = ease(clamp(p * 1.05f))
        val k = mix(1f, 1.5f, ease(clamp(p * 1.3f)))
        val arc = mix(.36f, .97f, round)
        lens[Part.GLOW] = max(if (lit) .5f else 0f, clamp((p + .08f) * 3.4f))
        lens[Part.LIGHT_X] = 0f
        lens[Part.LIGHT_Y] = mix(domeTop + 96 - lens.y, 0f, round)
        lens[Part.LIGHT_RADIUS] = mix(82 * k, r * .835f, e)
        lens[Part.LIGHT_WIDTH] = mix(20f, r * .082f, e)
        lens[Part.FROM] = crescent(arc)
        lens[Part.ARC] = arc
        lens[Part.TAPER] = 1 - ease(clamp(p * 1.4f - .2f))
        lens[Part.AURA] = mix(if (lit) 1f else 0f, .9f, clamp(p * 2))
        lens.redraw()
    }

    /** The finger is gone. The glass lets go when it was pulled far enough, or flicked, and [lifted] by the user. */
    fun release(vy: Float, lifted: Boolean = true): Pull {
        if (!held) return Pull.FELL_BACK
        held = false
        val p = pulled
        sx.at = lens.x; sy.at = lens.y; sr.at = lens.r
        sx.to = lens.x; sy.to = lens.y; sr.to = lens.r
        sx.speed = 0f; sr.speed = 0f
        sy.speed = clamp(vy, -2200f, 2200f)
        if (lifted && (p > ENOUGH || (vy < -FLICK && p > .12f))) {
            beat = false
            leaving = true
            return Pull.LET_GO
        }
        fallBack()
        return if (lifted && abs(p) < .03f) Pull.TAPPED.also { shake(.04f) } else Pull.FELL_BACK
    }

    private fun fallBack() {
        feel(170f, 19f)
        pulled = 0f
        toDome(if (lit) 1.16f else 1f)
        ease(Part.GLOW, if (lit) .4f else 0f, 6f)
        ease(Part.AURA, if (lit) 1f else 0f, 6f)
        ease(Part.HAZE, .55f)
    }

    /** For people who tap or use a switch: the same thing a full pull does. */
    fun letGo() {
        held = false
        beat = false
        pulled = 1f
        leaving = true
        wake()
    }

    /** What the pull was for has happened, and there is a new page under the glass. */
    fun pullDone() {
        pulled = 0f
        gone = 0f
        leaving = false
    }

    companion object {
        /** The middle of the crescent, a little below the right. */
        const val LIT = .62f
        const val ENOUGH = .42f
        const val FLICK = 550f

        /** A step of the timer's ring that needs no easing, as a part of the ring. */
        const val NEAR = .002f

        /** How long the page stays after the glass was let go, in seconds. The glass flies over it and shows it, larger and bent. */
        const val LEAVE = .42f

        /** What [Lens.bandInside] sets in every frame. */
        private val BAND = listOf(Part.LIGHT_X, Part.LIGHT_Y, Part.LIGHT_RADIUS, Part.LIGHT_WIDTH, Part.FROM, Part.TAPER)
    }
}
