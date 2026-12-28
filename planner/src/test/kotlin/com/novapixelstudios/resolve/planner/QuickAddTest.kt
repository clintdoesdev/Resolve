package com.novapixelstudios.resolve.planner

import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuickAddTest {
    private val tuesday = LocalDate.of(2027, 2, 9)
    private val quick = QuickAdd(tuesday)

    private fun check(
        line: String, title: String, date: LocalDate? = null, time: String? = null, minutes: Int? = null,
        every: Set<DayOfWeek> = emptySet(), must: Boolean = false,
    ) {
        val r = quick.read(line)
        assertEquals(title, r.title, line)
        assertEquals(date, r.date, "$line: date")
        assertEquals(time?.let(LocalTime::parse), r.time, "$line: time")
        assertEquals(minutes, r.minutes, "$line: minutes")
        assertEquals(every, r.every, "$line: every")
        assertEquals(must, r.must, "$line: must")
    }

    @Test
    fun `the lines from the plan`() {
        check("Run 5 km tomorrow 6:30", "Run 5 km", tuesday.plusDays(1), "06:30")
        check("Call landlord tomorrow 10am 15 min", "Call landlord", tuesday.plusDays(1), "10:00", 15)
    }

    @Test
    fun `dates in the ways people write them`() {
        check("Pay rent today", "Pay rent", tuesday)
        check("Pay rent friday", "Pay rent", LocalDate.of(2027, 2, 12))
        check("Pay rent on Tue", "Pay rent", LocalDate.of(2027, 2, 16))
        check("Pay rent next friday", "Pay rent", LocalDate.of(2027, 2, 19))
        check("Pay rent next monday", "Pay rent", LocalDate.of(2027, 2, 15))
        check("Dentist 14 Feb 9:15", "Dentist", LocalDate.of(2027, 2, 14), "09:15")
        check("Dentist on March 3rd", "Dentist", LocalDate.of(2027, 3, 3))
        check("Renew passport 5 January", "Renew passport", LocalDate.of(2028, 1, 5))
        check("Finish CV in 3 days", "Finish CV", tuesday.plusDays(3))
        check("Finish CV in 2 weeks", "Finish CV", tuesday.plusWeeks(2))
    }

    @Test
    fun `times in the ways people write them`() {
        check("Gym at 7", "Gym", time = "07:00")
        check("Gym at 5", "Gym", time = "17:00")
        check("Gym 5pm", "Gym", time = "17:00")
        check("Gym 12am", "Gym", time = "00:00")
        check("Gym 18.45", "Gym", time = "18:45")
        check("Lunch with Ada at noon", "Lunch with Ada", time = "12:00")
        check("Edit video tonight", "Edit video", tuesday, "20:00")
    }

    @Test
    fun `lengths in the ways people write them`() {
        check("Write for 2 hours", "Write", minutes = 120)
        check("Write 1h30", "Write", minutes = 90)
        check("Write 1 h 30 min", "Write", minutes = 90)
        check("Write 1.5 hours", "Write", minutes = 90)
        check("Write half an hour", "Write", minutes = 30)
        check("Write 45mins", "Write", minutes = 45)
    }

    @Test
    fun `things that repeat`() {
        check("Read 30 pages every day at 19:00 for 45 min", "Read 30 pages", time = "19:00", minutes = 45, every = DayOfWeek.entries.toSet())
        check("Gym every mon wed fri 6am 1h must", "Gym", time = "06:00", minutes = 60, every = setOf(MONDAY, WEDNESDAY, FRIDAY), must = true)
        check("Stand-up every monday and friday 9:30", "Stand-up", time = "09:30", every = setOf(MONDAY, FRIDAY))
        check("Reply to clients weekdays", "Reply to clients", every = DayOfWeek.entries.take(5).toSet())
    }

    @Test
    fun `numbers that mean something else stay in the title`() {
        check("Read 30 pages", "Read 30 pages")
        check("Run 5 km", "Run 5 km")
        check("Swim 800 m", "Swim 800 m")
        check("Buy 2 bulbs", "Buy 2 bulbs")
        check("Watch episode 14", "Watch episode 14")
        check("Mustard and eggs", "Mustard and eggs")
        check("Monday report", "Report", LocalDate.of(2027, 2, 15))
        check("Maybe call Sunny", "Maybe call Sunny")
    }

    @Test
    fun `it says which words it used`() {
        val line = "Call landlord tomorrow 10am 15 min"
        val marks = quick.read(line).marks
        assertEquals(listOf("tomorrow", "10am", "15 min"), marks.map { line.substring(it.range) })
        assertEquals(listOf(MarkKind.WHEN, MarkKind.WHEN, MarkKind.LENGTH), marks.map { it.kind })
    }

    @Test
    fun `it never fails on odd input`() {
        for (line in listOf("", " ", "at", "every", "99:99", "in 0 days", "31 feb", "every every day", "!!!", "h", "tomorrow", "0 min")) {
            assertTrue(quick.read(line).title.length <= line.length, line)
        }
        assertNull(quick.read("99:99").time)
        assertNull(quick.read("31 feb").date)
        assertEquals("", quick.read("tomorrow").title)
    }
}
