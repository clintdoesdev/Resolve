package com.novapixelstudios.resolve.planner

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PaceTest {
    /** The example from the plan: 36 runs in twelve weeks, ten done after five. */
    private val start = LocalDate.of(2027, 1, 4)
    private val end = LocalDate.of(2027, 3, 28)
    private val runs = Pace(amount = 36.0, done = 10.0, start = start, end = end, today = start.plusWeeks(5))

    @Test
    fun `needed per week is what is left over the weeks that are left`() {
        assertEquals(12.0, runs.weeks)
        assertEquals(7.0, runs.weeksLeft)
        assertEquals(15.0, runs.expected)
        assertEquals(5.0, runs.behind)
        assertEquals(26 / 7.0, runs.needed, 1e-9)
        assertEquals(PaceState.SLIPPING, runs.state)
    }

    @Test
    fun `there are three honest ways out`() {
        val (more, longer, lower) = runs.ways()
        assertEquals(Way.DoMore(4.0, end), more)
        assertEquals(Way.TakeLonger(2.0, LocalDate.of(2027, 5, 9)), longer)
        assertEquals(Way.AimLower(3.0, 31.0, end), lower)
    }

    @Test
    fun `the design's three goals read the way they are drawn`() {
        val q1 = Quarter(2027, 1)
        val today = LocalDate.of(2027, 2, 9)
        fun pace(amount: Double, done: Double) = Pace(amount, done, q1.start, q1.end, today).state
        assertEquals(PaceState.SLIPPING, pace(36.0, 11.0))
        assertEquals(PaceState.ON_PACE, pace(4.0, 2.0))
        assertEquals(PaceState.AHEAD, pace(6.0, 3.0))
        assertEquals(PaceState.LANDED, pace(6.0, 6.0))
    }

    @Test
    fun `the first day is never behind`() {
        val fresh = runs.copy(done = 0.0, today = start)
        assertEquals(PaceState.ON_PACE, fresh.state)
        assertEquals(3.0, fresh.actual, "with nothing to go on, assume the plan")
    }

    @Test
    fun `slow targets are planned in weeks, not in fractions`() {
        val studies = Pace(4.0, 0.0, start, end, start.plusWeeks(6))
        val more = assertIs<Way.DoMore>(studies.ways().first())
        assertEquals("1 a week", Say.perWeek(more.perWeek))
        assertEquals("one every 3 weeks", Say.perWeek(studies.planned))
    }

    @Test
    fun `nothing is asked of a target that landed or has run out`() {
        assertTrue(runs.copy(done = 36.0).ways().isEmpty())
        val over = runs.copy(today = end.plusDays(1))
        assertTrue(over.ways().none { it is Way.DoMore || it is Way.AimLower })
    }

    @Test
    fun `quarters know their dates`() {
        assertEquals(Quarter(2027, 1), Quarter.of(LocalDate.of(2027, 3, 31)))
        assertEquals(LocalDate.of(2027, 6, 30), Quarter(2027, 2).end)
        assertEquals(Quarter(2028, 1), Quarter(2027, 4).next)
        assertTrue(Quarter(2027, 1).closingOn(LocalDate.of(2027, 3, 25)))
        assertTrue(!Quarter(2027, 1).closingOn(LocalDate.of(2027, 3, 24)))
    }
}
