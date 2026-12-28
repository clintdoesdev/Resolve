package com.novapixelstudios.resolve.planner

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DraftTest {
    private val tuesday = LocalDate.of(2027, 2, 9)
    private val everyDay = DayOfWeek.entries.toSet()
    private val run = Step(1, targetId = 1, title = "Run 5 km", minutes = 40, days = everyDay, start = LocalTime.of(6, 30), must = true, from = tuesday)
    private val clients = Step(2, title = "Reply to clients", minutes = 30, days = everyDay, from = tuesday)
    private val study = Step(3, targetId = 2, title = "Write case study 3", minutes = 90, days = setOf(DayOfWeek.MONDAY), from = tuesday, start = LocalTime.of(9, 0))
    private val moved = Item(id = 9, day = tuesday, title = "Pay power bill", minutes = 10, movedFrom = 4, moves = 1)
    private val asked = Item(id = 10, day = tuesday, title = "Call landlord", minutes = 15, start = LocalTime.of(10, 0))
    private val slipping = Pace(36.0, 10.0, tuesday.minusWeeks(5), tuesday.plusWeeks(7), tuesday)

    private fun draft(free: Int = 360, rest: Boolean = false, pace: (Long) -> Pace? = { null }, someday: List<Item> = emptyList()) =
        Drafter.draft(tuesday, free, listOf(asked, moved), listOf(clients, study, run), pace, someday, rest)

    @Test
    fun `it fills up in a fixed order`() {
        val list = draft(pace = { slipping })
        assertEquals(
            listOf(Why.MOVED_HERE, Why.ALREADY_PLANNED, Why.FIXED_TIME, Why.DUE, Why.BEHIND),
            list.map { it.why },
        )
        assertEquals("Write case study 3", list.last().item.title)
        assertTrue(list.all { it.picked })
    }

    @Test
    fun `it stops adding when the hours run out`() {
        val list = draft(free = 100, pace = { slipping })
        assertEquals(listOf(true, true, true, true, false), list.map { it.picked })
        assertEquals(95, list.filter { it.picked }.sumOf { it.item.minutes })
    }

    @Test
    fun `what is on pace is not added on its days off`() {
        assertTrue(draft().none { it.item.title == "Write case study 3" })
    }

    @Test
    fun `a step is never drafted twice`() {
        val there = run.let { Item(id = 11, day = tuesday, title = it.title, stepId = it.id) }
        val list = Drafter.draft(tuesday, 360, listOf(there), listOf(run), { null })
        assertEquals(1, list.size)
    }

    @Test
    fun `things without a date are offered, not picked`() {
        val cv = Item(id = 12, day = SOMEDAY, title = "Update the CV", minutes = 45)
        val last = draft(someday = listOf(cv)).last()
        assertEquals(Why.NO_DATE, last.why)
        assertFalse(last.picked)
        assertEquals(tuesday, last.item.day)
    }

    @Test
    fun `a rest day adds nothing by itself`() {
        assertEquals(listOf(Why.MOVED_HERE, Why.ALREADY_PLANNED), draft(rest = true, pace = { slipping }).map { it.why })
    }

    @Test
    fun `at most three musts are suggested, and each has a time`() {
        val steps = List(5) { run.copy(id = 20L + it, start = LocalTime.of(8 + it, 0)) } + run.copy(id = 30, start = null)
        val list = Drafter.draft(tuesday, 900, emptyList(), steps, { null })
        assertEquals(3, list.count { it.item.must })
        assertTrue(list.filter { it.item.must }.all { it.item.start != null })
    }

    @Test
    fun `finished and stopped steps leave the plan`() {
        assertFalse(run.copy(finishedOn = tuesday).runsOn(tuesday))
        assertFalse(run.copy(stopped = true).runsOn(tuesday))
        assertFalse(run.copy(from = tuesday.plusDays(1)).runsOn(tuesday))
        assertTrue(run.copy(days = emptySet(), due = tuesday).runsOn(tuesday))
    }
}
