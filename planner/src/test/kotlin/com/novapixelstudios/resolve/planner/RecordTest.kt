package com.novapixelstudios.resolve.planner

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RecordTest {
    private val today = LocalDate.of(2027, 2, 9)
    private val item = Item(id = 1, day = today.minusDays(1), title = "Read", minutes = 45)

    private fun marks(vararg ends: DayEnd) = ends.mapIndexed { i, end -> DayMark(today.minusDays((ends.size - i).toLong()), end) }

    @Test
    fun `rest keeps a run going and an open day ends it`() {
        val r = Record.runs(marks(DayEnd.RESOLVED, DayEnd.REST, DayEnd.RESOLVED, DayEnd.LEFT_OPEN, DayEnd.RESOLVED, DayEnd.RESOLVED))
        assertEquals(Runs(now = 2, best = 3), r)
    }

    @Test
    fun `today does not count until it is resolved`() {
        val before = marks(DayEnd.RESOLVED, DayEnd.RESOLVED)
        assertEquals(2, Record.runs(before + DayMark(today, DayEnd.TODAY)).now)
        assertEquals(3, Record.runs(before + DayMark(today, DayEnd.RESOLVED)).now)
    }

    @Test
    fun `how a day ended`() {
        val signed = Day(today.minusDays(1), signedAt = 1)
        val done = Rules.done(item, 5)
        assertEquals(DayEnd.LEFT_OPEN, Record.mark(signed.date, today, signed, listOf(item), rest = false).end)
        assertEquals(DayEnd.RESOLVED, Record.mark(signed.date, today, signed.copy(closedAt = 6), listOf(done), rest = false).end)
        assertEquals(DayEnd.NOT_SIGNED, Record.mark(signed.date, today, null, emptyList(), rest = false).end)
        assertEquals(DayEnd.REST, Record.mark(signed.date, today, null, emptyList(), rest = true).end)
        assertEquals(DayEnd.TODAY, Record.mark(today, today, signed.copy(date = today), listOf(item), rest = false).end)
        assertEquals(DayEnd.AHEAD, Record.mark(today.plusDays(1), today, null, emptyList(), rest = false).end)
    }

    @Test
    fun `the score is apart from the record`() {
        val done = Rules.done(item, 5)
        val dropped = Rules.drop(item, Reason.BLOCKED, 5)
        assertEquals(66, Record.score(listOf(done, done, dropped)))
        assertNull(Record.score(listOf(item)))
    }

    @Test
    fun `reasons are counted, most common first`() {
        val items = listOf(Reason.FORGOT, Reason.OUT_OF_TIME, Reason.OUT_OF_TIME).map { Rules.drop(item, it, 5) } + Rules.done(item, 5)
        assertEquals(listOf(Reason.OUT_OF_TIME to 2, Reason.FORGOT to 1), Record.reasons(items))
    }

    @Test
    fun `planned time against real time`() {
        fun took(minutes: Int, step: Long? = 3) = item.copy(state = State.DONE, minutes = 90, tookMinutes = minutes, stepId = step, title = "Case studies")
        val h = Record.honest(listOf(took(120), took(130), took(20, step = 4))).single()
        assertEquals(90, h.planned)
        assertEquals(125, h.real)
        assertEquals(35, h.off)
        assertEquals(125, Record.fitting(h))
        assertEquals(130, Record.fitting(h.copy(real = 126)))
    }

    @Test
    fun `words for lengths, numbers and days`() {
        assertEquals("45 min", Say.minutes(45))
        assertEquals("2 h", Say.minutes(120))
        assertEquals("1 h 30 min", Say.minutes(90))
        assertEquals("5.2", Say.number(5.2))
        assertEquals("1,200", Say.number(1200.0))
        assertEquals("Six things", Say.things(6))
        assertEquals("One thing", Say.things(1))
        assertEquals("tomorrow", Say.near(today.plusDays(1), today))
        assertEquals("Friday", Say.near(today.plusDays(3), today))
        assertEquals("Tuesday, 9 February", Say.longDate(today))
    }
}
