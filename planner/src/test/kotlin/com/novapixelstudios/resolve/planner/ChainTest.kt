package com.novapixelstudios.resolve.planner

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ChainTest {
    private val monday = LocalDate.of(2027, 2, 1)

    /** d done, r rest, x missed, t today. */
    private fun marks(days: String) = days.mapIndexed { i, c ->
        DayMark(monday.plusDays(i.toLong()), when (c) { 'd' -> DayEnd.RESOLVED; 'r' -> DayEnd.REST; 'x' -> DayEnd.LEFT_OPEN; 'n' -> DayEnd.NOT_SIGNED; 't' -> DayEnd.TODAY; else -> DayEnd.AHEAD })
    }
    private fun chain(days: String, kept: (LocalDate) -> Boolean = { false }) = Chain.of(marks(days), kept)
    private fun Chain.kinds() = links.joinToString("") { when (it.kind) { LinkKind.DONE -> "d"; LinkKind.REST -> "r"; LinkKind.SPARE -> "s"; LinkKind.MENDED -> "m"; LinkKind.MISSED -> "x"; LinkKind.TODAY -> "t" } }

    @Test
    fun `rest keeps a chain going and a missed day ends it`() {
        val c = chain("drdxdd")
        assertEquals(2, c.now)
        assertEquals(3, c.best)
        assertEquals("drdxdd", c.kinds())
        assertEquals(listOf(1, 2, 3, 0, 1, 2), c.links.map { it.run })
    }

    @Test
    fun `today does not count until it is closed`() {
        assertEquals(2, chain("ddt").now)
        assertEquals(3, chain("ddd").now)
        assertEquals(LinkKind.TODAY, chain("ddt").links.last().kind)
    }

    @Test
    fun `seven days earn a spare link, and two is the most`() {
        assertEquals(0, chain("d".repeat(6)).spares)
        assertEquals(1, chain("d".repeat(7)).spares)
        assertEquals(2, chain("d".repeat(14)).spares)
        assertEquals(2, chain("d".repeat(30)).spares)
        assertEquals(1, chain("d".repeat(6)).nextSpare)
        assertEquals(7, chain("d".repeat(7)).nextSpare)
        assertNull(chain("d".repeat(14)).nextSpare)
    }

    @Test
    fun `a missed day uses up a spare and the chain holds`() {
        val c = chain("d".repeat(7) + "xdd")
        assertEquals("dddddddsdd", c.kinds())
        assertEquals(9, c.now)
        assertEquals(0, c.spares)
        // The next one finds no spare.
        assertEquals(0, chain("d".repeat(7) + "xddx").now)
    }

    @Test
    fun `without a spare it is mended by two days with every must kept`() {
        val c = chain("ddddxdd") { true }
        assertEquals("ddddmdd", c.kinds())
        assertEquals(6, c.now)
        assertEquals(listOf(1, 2, 3, 4, 4, 5, 6), c.links.map { it.run })
        assertEquals("ddddxdd", chain("ddddxdd") { false }.kinds())
        assertEquals("ddddxdd", chain("ddddxdd") { it.dayOfMonth != 7 }.kinds())
        // Rest in between does no harm.
        assertEquals("ddddmdrd", chain("ddddxdrd") { true }.kinds())
        // Crossing seven on the way earns the spare all the same.
        assertEquals(1, chain("ddddddxdd") { true }.spares)
    }

    @Test
    fun `two missed days in a row are not mended`() {
        assertEquals("dddxxdd", chain("dddxxdd") { true }.kinds())
        assertEquals("dddnndd".replace('n', 'x'), chain("dddnndd") { true }.kinds())
    }

    @Test
    fun `it says what can still be mended`() {
        assertEquals(4, chain("ddddxt").mendable)
        assertEquals(4, chain("ddddxdt").mendable)
        assertNull(chain("ddddxddt").mendable)
        assertNull(chain("dddxxt").mendable)
        assertNull(chain("ddddt").mendable)
    }

    @Test
    fun `the longest stretch between two days`() {
        val c = chain("ddx" + "d".repeat(9) + "xddxd")
        val s = c.longest(monday, monday.plusDays(40))!!
        assertEquals(monday.plusDays(3), s.from)
        assertEquals(monday.plusDays(14), s.to)
        assertEquals(11, s.run)
        assertEquals(1, s.spares)
        assertNull(c.longest(monday.minusDays(9), monday.minusDays(1)))
    }

    @Test
    fun `days before the first one do not count`() {
        val today = monday.plusDays(3)
        val signed = Day(monday, signedAt = 1, closedAt = 2)
        val h = History(today, monday, listOf(signed), listOf(DayWork(monday, 3, 0, 2, 70, 2, 1)), Hours(restDays = setOf(DayOfWeek.TUESDAY)))
        assertEquals(listOf(DayEnd.RESOLVED, DayEnd.REST, DayEnd.NOT_SIGNED, DayEnd.TODAY), h.marks.map { it.end })
        val t = h.total(monday.minusDays(20), monday.plusDays(20))
        assertEquals(Total(days = 4, active = 1, done = 2, minutes = 70, musts = 2, kept = 1), t)
        assertEquals(50, t.keptPart)
        assertEquals(0, History.empty(today).chain.now)
    }

    @Test
    fun `a goal has its own chain`() {
        val run = Step(1, 1, "Run", days = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.SATURDAY), from = monday)
        fun d(vararg n: Int) = n.map { monday.plusDays(it.toLong()) }
        // Three a week: two full weeks, and this one still open.
        val weeks = GoalRuns.of(listOf(run), d(0, 2, 5, 7, 9, 12, 14), monday.plusDays(15))!!
        assertEquals(2, weeks.count)
        assertEquals(listOf(true, true, null), weeks.last)
        val read = Step(2, 1, "Read", days = DayOfWeek.entries.toSet(), from = monday)
        val days = GoalRuns.of(listOf(read), d(0, 2, 3, 4), monday.plusDays(5))!!
        assertEquals(3, days.count)
        assertEquals(listOf(true, false, true, true, true, null), days.last)
        assertEquals(4, GoalRuns.of(listOf(read), d(0, 2, 3, 4, 5), monday.plusDays(5))!!.count)
        assertNull(GoalRuns.of(listOf(read), emptyList(), monday))
        assertNull(GoalRuns.of(listOf(read.copy(stopped = true)), d(0), monday))
    }

    @Test
    fun `what a year came to`() {
        val from = LocalDate.of(2026, 12, 28)
        val days = (0L..3L).map { Day(from.plusDays(it), signedAt = 1, closedAt = 2) }
        val work = days.map { DayWork(it.date, 3, 0, 3, 90, 1, 1) }
        val h = History(LocalDate.of(2027, 1, 1), from, days, work, Hours())
        val a = Item(id = 1, day = from, title = "Call the bank", state = State.MOVED, movedTo = 2)
        val b = a.copy(id = 2, day = from.plusDays(1), movedFrom = 1, movedTo = 3, moves = 1)
        val c = a.copy(id = 3, day = from.plusDays(2), movedFrom = 2, movedTo = null, moves = 2, state = State.DONE, answeredAt = 5, tookMinutes = 6)
        val book = YearBook.of(2026, h, listOf(a, b, c), listOf(YearBook.landing("Books", listOf(1f, 1.4f)), YearBook.landing("Runs", listOf(1f, .5f))), BestHours.of(emptyList()) { from.atStartOfDay() })
        assertEquals(4, book.closed)
        assertEquals(4, book.outOf)
        assertEquals(4, book.longest!!.run)
        assertEquals(360, book.total.minutes)
        assertNull(book.brightest)
        assertNull(book.best)
        assertEquals(Stubborn("Call the bank", 2, 6, from, from.plusDays(2)), book.stubborn)
        assertEquals(listOf(true, false), book.goals.map { it.landed })
        assertNotNull(book)
    }
}
