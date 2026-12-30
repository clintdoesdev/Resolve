package com.novapixelstudios.resolve.planner

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WalkTest {
    private val chance = Random(7)

    /** Fifty readings a second, the way a phone sends them, with the little noise that every sensor has. */
    private fun Walk.carry(seconds: Double, from: Double = 0.0, move: (Double) -> Double): Int {
        repeat((seconds * 50).toInt()) { i ->
            val t = from + i / 50.0
            val pull = 9.81 + move(t) + (chance.nextDouble() - .5) * .12
            // Held at an angle, so the pull is spread over two axes.
            feel(1000 + (t * 1000).toLong(), .1f, (pull * .6).toFloat(), (pull * .8).toFloat())
        }
        return steps
    }

    /** Someone who walks: a push for every step, sharper at the top than at the bottom. */
    private fun walking(perSecond: Double, push: Double): (Double) -> Double = { t -> push * (max(0.0, sin(2 * PI * perSecond * t)).pow(1.6) * 1.5 - .5) }

    @Test
    fun `a walk is counted, slow or fast`() {
        for ((pace, push) in listOf(1.3 to 1.3, 1.8 to 1.6, 2.3 to 2.6)) {
            val steps = Walk().carry(12.0, move = walking(pace, push))
            assertTrue(steps in (pace * 12 * .9).toInt()..(pace * 12 * 1.08).toInt() + 1, "$steps steps at $pace a second")
        }
    }

    @Test
    fun `a phone on the bed, a bump and a slow turn are not steps`() {
        assertEquals(0, Walk().carry(20.0) { 0.0 })
        assertEquals(0, Walk().carry(10.0) { t -> if (t in 4.0..4.1) 9.0 else 0.0 })
        assertEquals(0, Walk().carry(20.0) { t -> .5 * sin(2 * PI * .2 * t) })
    }

    @Test
    fun `two pushes with a long wait between them never add up`() {
        assertEquals(0, Walk().carry(40.0) { t -> if (t % 4.0 < .12) 5.0 else 0.0 })
    }

    @Test
    fun `it goes on counting after a stop`() {
        val walk = Walk()
        val first = walk.carry(5.0, move = walking(1.8, 1.8))
        assertEquals(first, walk.carry(4.0, from = 5.0) { 0.0 })
        assertTrue(walk.carry(5.0, from = 9.0, move = walking(1.8, 1.8)) >= first + 7)
    }
}
