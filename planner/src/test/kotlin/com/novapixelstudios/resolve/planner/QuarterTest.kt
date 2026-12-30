package com.novapixelstudios.resolve.planner

import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuarterTest {
    private val q2 = Quarter(2027, 2)
    private val runs = Target(id = 1, goalId = 1, title = "39 runs", amount = 39.0, unit = "runs", quarter = q2)
    private fun step(vararg days: DayOfWeek, minutes: Int = 40, counts: Counts = Counts.EACH_TIME, id: Long = 1) =
        Step(id = id, targetId = 1, title = "Run", minutes = minutes, days = days.toSet(), counts = counts, from = q2.start)

    @Test
    fun `a quarter knows its days and its neighbours`() {
        assertEquals(listOf(90, 91, 92, 92), (1..4).map { Quarter(2027, it).days })
        assertEquals(Quarter(2026, 4), Quarter(2027, 1).before)
        assertEquals(q2, q2.next.before)
    }

    @Test
    fun `thirteen weeks hold every day of a quarter`() {
        for (n in 1..4) {
            val q = Quarter(2027, n)
            val first = LocalDate.of(2026, 12, 1)
            val days = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= q.end }.map { Day(it, signedAt = 1, closedAt = 2) }.toList()
            val book = QuarterBook.of(q, History(q.end, first, days, days.map { DayWork(it.date, 1, 0, 1, 30, 0, 0) }, Hours()))
            assertEquals(13, book.weeks.size)
            assertEquals(q.days, book.weeks.sumOf { it.days })
            assertEquals(q.days, book.resolved)
            assertEquals(q.days, book.days)
        }
        val today = q2.start.plusDays(9)
        val young = QuarterBook.of(q2, History(today, q2.start.plusDays(7), emptyList(), emptyList(), Hours()))
        assertEquals(3, young.days)
        assertEquals(0, young.resolved)
    }

    @Test
    fun `a number that stays leaves the steps alone`() {
        val often = listOf(step(MONDAY, WEDNESDAY, THURSDAY, FRIDAY, SUNDAY))
        val ask = Ask.of(runs, often, 39.0, 0.0, q2.start.minusDays(3))
        assertEquals(often, ask.steps)
        assertEquals(runs, ask.target)
        assertEquals(3.0, ask.perWeek, 1e-9)
        assertEquals(200, ask.minutes)
        assertNull(ask.each)
    }

    @Test
    fun `a bigger number adds the days it takes, and a smaller one gives some back`() {
        val steps = listOf(step(MONDAY, WEDNESDAY, FRIDAY))
        val more = Ask.of(runs, steps, 65.0, 0.0, q2.start, rest = setOf(SUNDAY))
        assertEquals(5, more.steps.single().days.size)
        assertTrue(SUNDAY !in more.steps.single().days)
        assertEquals(200, more.minutes)
        assertEquals("65 runs", more.target.title)
        val less = Ask.of(runs, steps, 26.0, 0.0, q2.start)
        assertEquals(2, less.steps.single().days.size)
        // Someone who runs more often than the number needs keeps that lead, in proportion.
        val eager = Ask.of(runs, listOf(step(MONDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY)), 26.0, 0.0, q2.start)
        assertEquals(4, eager.steps.single().days.size)
        // Half way through, what is done counts.
        val late = Ask.of(runs, steps, 40.0, 30.0, q2.start.plusWeeks(8))
        assertEquals(2.0, late.perWeek, 1e-9)
        assertEquals(3, late.steps.single().days.size)
    }

    @Test
    fun `a number that is logged says how much one time has to add`() {
        val pages = Target(id = 1, goalId = 1, title = "910 pages", amount = 910.0, unit = "pages", quarter = q2)
        val steps = listOf(step(MONDAY, WEDNESDAY, FRIDAY, SATURDAY, SUNDAY, counts = Counts.LOGGED_NUMBER, minutes = 30))
        assertEquals(14.0, Ask.of(pages, steps, 910.0, 0.0, q2.start).each!!, 1e-6)
        // Without a record there is no telling how many days it takes, so the days stay.
        assertEquals(steps, Ask.of(pages, steps, 1820.0, 0.0, q2.start).steps)
        assertEquals(7, Ask.of(pages, steps, 1820.0, 0.0, q2.start, perTime = 20.0).steps.single().days.size)
    }

    @Test
    fun `something without a step asks for no time yet`() {
        val ask = Ask.of(runs, emptyList(), 52.0, 0.0, q2.start)
        assertEquals(0, ask.minutes)
        assertEquals(4.0, ask.perWeek, 1e-9)
    }

    @Test
    fun `the slider has round steps and always the number itself`() {
        assertEquals((1..8).map { it.toDouble() }, Ask.scale(4.0))
        assertEquals((1..5).map { it.toDouble() }, Ask.scale(1.0))
        assertTrue(36.0 in Ask.scale(36.0) && 72.0 in Ask.scale(36.0) && 2.0 in Ask.scale(36.0))
        assertTrue(37.0 in Ask.scale(37.0) && 38.0 in Ask.scale(37.0))
        assertEquals(1_000_000.0, Ask.scale(500_000.0).last())
        assertTrue(Ask.scale(500_000.0).size <= 50)
    }
}
