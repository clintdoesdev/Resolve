package com.novapixelstudios.resolve.planner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.LocalDate

class ReplanTest {
    private val q1 = Quarter(2027, 1)
    private val today: LocalDate = LocalDate.of(2027, 2, 8)
    private val runs = Target(id = 1, goalId = 1, title = "36 runs", amount = 36.0, unit = "runs", quarter = q1, start = LocalDate.of(2027, 1, 4), end = LocalDate.of(2027, 3, 28))
    private val run = Step(id = 1, targetId = 1, title = "Run 5 km", days = setOf(TUESDAY, THURSDAY, SATURDAY), from = q1.start)

    private fun ways() = Pace.of(runs, 10.0, today).ways()

    @Test fun `doing more adds a day, and never the rest day`() {
        val more = ways().filterIsInstance<Way.DoMore>().single()
        val plan = Replan.apply(more, runs, listOf(run), 10.0, today, rest = setOf(SUNDAY))
        assertEquals(runs, plan.target)
        assertEquals(setOf(TUESDAY, THURSDAY, SATURDAY, MONDAY), plan.steps.single().days)
    }

    @Test fun `taking longer moves the date and leaves the week alone`() {
        val later = ways().filterIsInstance<Way.TakeLonger>().single()
        val plan = Replan.apply(later, runs, listOf(run), 10.0, today)
        assertEquals(LocalDate.of(2027, 5, 9), plan.target.end)
        assertEquals(36.0, plan.target.amount, 0.0)
        assertEquals(run, plan.steps.single())
    }

    @Test fun `aiming lower changes the number and its name`() {
        val lower = ways().filterIsInstance<Way.AimLower>().single()
        val plan = Replan.apply(lower, runs, listOf(run), 10.0, today)
        assertEquals(31.0, plan.target.amount, 0.0)
        assertEquals("31 runs", plan.target.title)
        assertEquals("a name the user wrote stays", "All the runs", Replan.apply(lower, runs.copy(title = "All the runs"), listOf(run), 10.0, today).target.title)
        assertEquals(3, plan.steps.single().days.size)
    }

    @Test fun `fewer times a week drops the day that is closest to another one`() {
        val every = run.copy(days = setOf(MONDAY, TUESDAY, FRIDAY))
        val plan = Replan.apply(Way.AimLower(2.0, 20.0, runs.end), runs, listOf(every), 10.0, today)
        assertEquals(2, plan.steps.single().days.size)
        assertTrue(FRIDAY in plan.steps.single().days)
    }

    @Test fun `steps that end get new dates, and the last one lands on the last day`() {
        val target = Target(id = 2, goalId = 2, title = "Four case studies", amount = 4.0, unit = "case studies", quarter = q1, start = q1.start, end = LocalDate.of(2027, 3, 28))
        val steps = (1L..4L).map { Step(id = it, targetId = 2, title = "Case study $it", counts = Counts.WHEN_FINISHED, from = q1.start, finishedOn = if (it == 1L) LocalDate.of(2027, 1, 31) else null) }
        val plan = Replan.apply(Way.DoMore(.5, target.end), target, steps, 1.0, today)
        assertEquals(steps[0], plan.steps[0])
        assertEquals(listOf(LocalDate.of(2027, 2, 24), LocalDate.of(2027, 3, 12), LocalDate.of(2027, 3, 28)), plan.steps.drop(1).map { it.due })
        val lower = Replan.apply(Way.AimLower(.5, 3.0, target.end), target, steps, 1.0, today)
        assertEquals("Three case studies", lower.target.title)
        assertEquals("the one that is not needed any more has no date", null, lower.steps[3].due)
    }

    @Test fun `a number that is logged turns into sessions`() {
        val pages = Target(id = 3, goalId = 3, title = "1,200 pages", amount = 1200.0, unit = "pages", quarter = q1)
        val read = Step(id = 5, targetId = 3, title = "Read", counts = Counts.LOGGED_NUMBER, days = setOf(MONDAY, THURSDAY), from = q1.start)
        val plan = Replan.apply(Way.DoMore(120.0, pages.end), pages, listOf(read), 200.0, today, perTime = 30.0)
        assertEquals(4, plan.steps.single().days.size)
        assertEquals("without a history nothing is guessed", read, Replan.apply(Way.DoMore(120.0, pages.end), pages, listOf(read), 0.0, today).steps.single())
        assertEquals("a week has seven days", DayOfWeek.entries.toSet(), Replan.apply(Way.DoMore(900.0, pages.end), pages, listOf(read), 200.0, today, perTime = 30.0).steps.single().days)
    }
}
