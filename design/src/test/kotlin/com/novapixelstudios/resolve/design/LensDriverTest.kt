package com.novapixelstudios.resolve.design

import kotlin.test.assertEquals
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
        assertEquals(Pull.LET_GO, pull(lifted = true))
    }
}
