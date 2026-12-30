package com.novapixelstudios.resolve.design

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class LensDriverTest {
    private val glass = LensDriver()
    private fun pass(seconds: Float, frame: Float = 1 / 60f) = repeat((seconds / frame).toInt()) { glass.step(frame) }
    private val top get() = glass.lens.y - glass.lens.r

    @Test fun `it rests above the bar of the system, also when that is measured late`() {
        glass.resize(390f, 844f, 0f)
        glass.waitBelow()
        glass.resize(390f, 844f, 48f)
        pass(3f)
        assertEquals(844f - 172f - 48f, top, .5f)
    }

    @Test fun `an alarm that is turned on its side keeps its light`() {
        glass.resize(390f, 844f, 24f)
        glass.alarm()
        pass(2f)
        val light = glass.lens[Part.LIGHT_RADIUS]
        glass.resize(844f, 390f, 24f)
        pass(3f)
        assertEquals(light, glass.lens[Part.LIGHT_RADIUS], .5f)
        assertEquals(390f - 172f - 24f, top, .5f)
    }

    @Test fun `a closing ring lands on time on a slow phone`() {
        glass.resize(390f, 844f, 0f)
        glass.riseTo(300f, 120f, Light.LIME)
        glass.closeRing(1780)
        repeat(6) { glass.step(.3f) }
        assertEquals(1f, glass.lens[Part.ARC])
    }

    @Test fun `its light goes out where it is before another page lights it`() {
        glass.resize(390f, 844f, 0f)
        assertFalse(glass.goOut(), "nothing goes out that is not there")
        glass.come(360f, 140f, Light.LIME)
        pass(2f)
        assertTrue(glass.goOut())
        pass(.2f)
        assertTrue(glass.lens[Part.GLOW] < .05f)
        assertEquals(1f, glass.lens[Part.ARC], "the ring stays whole while its light fades")
        assertEquals(360f, glass.lens.y, .5f)
        assertEquals(1f, glass.lens[Part.ALPHA], .01f)
    }

    @Test fun `it only lets go for a finger that was lifted`() {
        glass.resize(390f, 844f, 0f)
        glass.waitBelow()
        pass(2f)
        fun pull(lifted: Boolean): Pull {
            glass.grab(195f, 780f)
            glass.pullTo(195f, 500f, 0f, -900f)
            return glass.release(-900f, lifted)
        }
        assertEquals(Pull.FELL_BACK, pull(lifted = false))
        pass(2f)
        assertTrue(glass.pulled == 0f)
        assertEquals(0f, glass.gone, "the page stays while nothing was let go")
        assertEquals(Pull.LET_GO, pull(lifted = true))
        pass(.5f)
        assertEquals(1f, glass.gone)
        glass.pullDone()
        assertEquals(0f, glass.gone + glass.pulled)
    }

    @Test fun `a slow phone is as far after half a second as a fast one`() {
        fun after(frame: Float): List<Float> {
            val glass = LensDriver()
            glass.resize(390f, 844f, 0f)
            glass.waitBelow()
            repeat((3 / frame).toInt()) { glass.step(frame) }
            glass.timer(384f, .8f)
            repeat((.5f / frame).toInt()) { glass.step(frame) }
            return listOf(glass.lens.y, glass.lens.r, glass.lens[Part.ARC] * 100, glass.lens[Part.GLOW] * 100)
        }
        after(1 / 60f).zip(after(1 / 8f)).forEach { (fast, slow) -> assertEquals(fast, slow, 15f) }
    }

    @Test fun `a timer sleeps from one second to the next`() {
        glass.resize(390f, 844f, 0f)
        glass.timer(384f, 1f)
        pass(4f)
        var left = 900
        repeat(20) {
            glass.timeLeft(--left / 900f)
            assertTrue(!glass.busy, "a quarter of an hour needs one picture a second")
            assertEquals(left / 900f, glass.lens[Part.ARC], .0003f)
        }
        glass.timeLeft(.5f)
        assertTrue(glass.busy, "five minutes more are a step that can be seen")
    }

    /** A loop that never sleeps draws sixty pictures a second for nothing, and empties a battery. */
    @Test fun `it comes to rest wherever it goes`() {
        val ways = mapOf<String, LensDriver.() -> Unit>(
            "a page" to { come(220f, 100f) }, "a page, with a sweep" to { come(220f, 100f, arc = .4f, sweep = true) }, "the timer" to { timer(300f, .6f) },
            "a closing ring" to { riseTo(300f, 120f, Light.LIME); closeRing(900) }, "after a pull" to { waitBelow(); step(.3f); become(220f, 100f) },
            "the bottom" to { waitBelow() }, "a word" to { read(300f) }, "away" to { come(220f, 100f); step(.3f); hide() },
        )
        for ((name, go) in ways) {
            val glass = LensDriver()
            // A size that is not the first guess, the way every real phone has one.
            glass.resize(360f, 640f, 24f)
            glass.go()
            var frames = 0
            while (glass.busy && frames < 900) { glass.step(1 / 60f); frames++ }
            assertTrue(frames < 600, "$name: still moving after $frames frames")
        }
    }
}
