package com.novapixelstudios.resolve.design

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class PaceTest {
    private val pace = Pace()
    private fun ms(n: Int) = n * 1_000_000L

    /** Feeds frames of [each] ms and returns how many it took to call the phone slow, or -1. */
    private fun feed(times: Int, each: (Int) -> Int): Int = (0 until times).firstOrNull { pace.tooSlow(ms(each(it))) } ?: -1

    @Test fun `a phone that keeps up is left alone`() = assertEquals(-1, feed(600) { if (it % 40 == 0) 90 else 17 })

    @Test fun `thirty frames a second is still fine`() = assertEquals(-1, feed(600) { 33 })

    @Test fun `the first second does not count`() = assertFalse((0 until 6).any { pace.tooSlow(ms(170)) })

    @Test fun `one long pause means nothing`() {
        feed(100) { 17 }
        assertFalse(pace.tooSlow(ms(2500)))
        assertEquals(-1, feed(200) { 17 })
    }

    @Test fun `twenty frames a second is too slow`() {
        assertTrue(feed(600) { 50 } in 20..60)
        assertFalse(pace.crawls)
    }

    @Test fun `a phone that nearly stands still does not have to wait long`() {
        assertTrue(feed(600) { 300 } in 5..12)
        assertTrue(pace.crawls)
    }
}
