package com.novapixelstudios.resolve.planner

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExtrasTest {
    private val today = LocalDate.of(2027, 2, 9)
    private fun ms(d: LocalDate, h: Int) = d.atTime(h, 5).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun ms(at: LocalDateTime) = at.toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun local(ms: Long): LocalDateTime = LocalDateTime.ofEpochSecond(ms / 1000, 0, ZoneOffset.UTC)

    private fun past(hour: Int, done: Int, not: Int) = List(done + not) { i ->
        val d = today.minusDays(i + 1L)
        Item(id = hour * 100L + i, day = d, title = "x", start = LocalTime.of(hour, 0), state = if (i < done) State.DONE else State.MOVED, startedAt = if (i < done) ms(d, hour) else null, answeredAt = 1)
    }

    @Test
    fun `the best two hours are the ones in which things get done`() {
        val hours = BestHours.of(past(8, 5, 5) + past(9, 9, 1) + past(10, 8, 1) + past(14, 2, 6) + past(20, 1, 1), ::local)
        assertEquals(.9f, hours[9].part)
        assertNull(hours[20].part)
        assertEquals(9..10, BestHours.window(hours))
        assertNull(BestHours.window(BestHours.of(past(9, 9, 1), ::local)))
    }

    @Test
    fun `it offers a better time only when there is room and a clear reason`() {
        val hours = BestHours.of(past(9, 9, 1) + past(10, 8, 1) + past(14, 2, 6) + past(11, 8, 2), ::local)
        val item = Item(id = 1, day = today.plusDays(1), title = "Case study 4", start = LocalTime.of(14, 0), minutes = 60)
        val now = today.atTime(16, 0)
        val better = BestHours.better(listOf(item), hours, now, Hours())!!
        assertEquals(LocalTime.of(9, 0), better.at)
        assertEquals(LocalTime.of(14, 0).hour, better.now.hour)
        val busy = Item(id = 2, day = item.day, title = "Class", start = LocalTime.of(8, 30), minutes = 60)
        assertNull(BestHours.better(listOf(item, busy), hours, now, Hours()))
        assertNull(BestHours.better(listOf(item.copy(start = LocalTime.of(11, 0))), hours, now, Hours()))
        assertNull(BestHours.better(listOf(item.copy(day = today)), hours, now, Hours()))
    }

    @Test
    fun `work for a big day is spread over free days`() {
        val exam = BigDay(1, "Exam", today.plusDays(10), 4, 90)
        val days = Prep.spread(exam, 4, today, { 0 }, { it.dayOfWeek == DayOfWeek.SUNDAY })
        assertEquals(4, days.toSet().size)
        assertTrue(days.all { it > today && it < exam.date.minusDays(1) && it.dayOfWeek != DayOfWeek.SUNDAY })
        assertEquals(days.sorted(), days)
        // A full day is passed over for the one next to it.
        val full = days[1]
        assertTrue(full !in Prep.spread(exam, 4, today, { if (it == full) 360 else 0 }, { it.dayOfWeek == DayOfWeek.SUNDAY }))
        // More blocks than days still all get one.
        assertEquals(5, Prep.spread(exam.copy(date = today.plusDays(3)), 5, today, { 0 }, { false }).size)
        assertEquals(emptyList(), Prep.spread(exam.copy(date = today.plusDays(1)), 2, today, { 0 }, { false }))
        assertEquals(10, exam.daysTo(today))
    }

    @Test
    fun `a routine is kept as lines and knows which part is on`() {
        val parts = listOf(Part("Water and stretch", 5), Part("Read ten pages", 10))
        assertEquals("5 Water and stretch\n10 Read ten pages", Routine.write(parts))
        assertEquals(parts, Routine.read(Routine.write(parts)))
        assertEquals(emptyList(), Routine.read(null))
        assertNull(Routine.write(emptyList()))
        assertEquals(15, Routine.minutes(parts))
        assertEquals(Spot(1, .5f, 5 * Item.MINUTE), Routine.at(parts, 10 * Item.MINUTE))
        assertNull(Routine.at(parts, 15 * Item.MINUTE))
        assertEquals(parts.take(1), Routine.fit(parts, 8))
        assertEquals(listOf(Part("Water and stretch", 3)), Routine.fit(parts, 3))
    }

    @Test
    fun `a routine is typed the way it is said`() {
        val typed = Routine.typed("Water and stretch 5\n- read 10 pages 15 min\n10 min plan the first must\n\nshower\nChapter 12")
        assertEquals(listOf(Part("Water and stretch", 5), Part("Read 10 pages", 15), Part("Plan the first must", 10), Part("Shower", 5), Part("Chapter", 12)), typed)
        assertEquals(typed, Routine.typed(Routine.text(typed)))
        assertEquals(Routine.MAX, Routine.typed((1..12).joinToString("\n") { "Thing no$it" }).size)
    }

    @Test
    fun `going on early keeps what the part really took`() {
        val item = Item(id = 1, day = today, title = "Morning", minutes = 20, state = State.RUNNING, startedAt = 0, parts = listOf(Part("Stretch", 5), Part("Read", 10), Part("Plan", 5)))
        assertEquals(Spot(0, .4f, 3 * Item.MINUTE), item.spot(2 * Item.MINUTE))
        val next = Rules.nextPart(item, 2 * Item.MINUTE + 30_000)
        assertEquals(listOf(150, null, null), next.parts.map { it.used })
        assertEquals(Spot(1, 0f, 10 * Item.MINUTE), next.spot(2 * Item.MINUTE + 30_000))
        assertEquals(17 * Item.MINUTE + 30_000, next.plannedMs)
        assertEquals(17 * Item.MINUTE + 30_000, next.endsAt)
        assertEquals(next.parts, Routine.read(Routine.write(next.parts)))
        // On the last part there is nothing to go on to.
        val last = Rules.nextPart(next, 13 * Item.MINUTE)
        assertEquals(last, Rules.nextPart(last, 14 * Item.MINUTE))
        // A copy on another day starts fresh, and so does one whose answer was taken back.
        assertEquals(item.parts, Rules.move(last, today.plusDays(1), Reason.TOO_TIRED, 1).copy.parts)
        // Each part says when it begins, and the last one ends like everything else.
        val plan = Plan(days = listOf(Day(today, signedAt = 1)), items = listOf(next.copy(startedAt = ms(today.atTime(9, 0)))))
        val now = today.atTime(9, 3)
        val due = plan.next(now, ::local, ms(now)).filter { it.item != null }.map { it.ring.stage to it.ring.at }
        assertEquals(listOf(Stage.TIME_UP to today.atTime(9, 17, 30), Stage.NEXT_PART to today.atTime(9, 12, 30)), due)
        assertTrue(plan.next(today.atTime(9, 14), ::local, ms(today.atTime(9, 14))).none { it.ring.stage == Stage.NEXT_PART })
    }

    @Test
    fun `the jar counts missed musts and nothing else`() {
        fun must(state: State, reason: Reason?, at: Long = 1000) = Item(day = today, title = "x", must = true, state = state, reason = reason, answeredAt = at)
        val items = listOf(must(State.DROPPED, Reason.FORGOT), must(State.MOVED, Reason.TOO_TIRED), must(State.MOVED, Reason.ROUGH_DAY), must(State.DONE, null), must(State.DROPPED, Reason.FORGOT, at = 10), must(State.DROPPED, Reason.NOT_NEEDED), must(State.MOVED, Reason.TOO_TIRED).copy(must = false))
        assertEquals(2, Jar.missed(items, since = 1000).size)
        assertEquals("₦4,000", Jar(each = 1000).say(4))
    }

    @Test
    fun `the evening save comes once, before closing time, when there is something to lose`() {
        val ladder = Ladder(Hours())
        val day = Day(today, signedAt = 1)
        val item = Item(id = 1, day = today, title = "Read")
        val now = today.atTime(16, 0)
        val ring = ladder.save(day, listOf(item), now, 12)!!
        assertEquals(Stage.SAVE, ring.stage)
        assertEquals(today.atTime(20, 30), ring.at)
        assertTrue(ring.loud)
        assertNull(ladder.save(day, listOf(item), today.atTime(20, 30), 12))
        assertNull(ladder.save(day, listOf(item), now, 2))
        assertNull(ladder.save(day.copy(closedAt = 2), emptyList(), now, 12))
        assertNull(ladder.save(day.copy(rest = true), listOf(item), now, 12))
        // A day that was never signed ends a chain as well.
        assertEquals(today.atTime(20, 30), ladder.save(Day(today), emptyList(), now, 12)!!.at)
        val due = Plan(days = listOf(day), items = listOf(item), atRisk = 12).next(now, ::local)
        assertEquals(listOf(Stage.SAVE, Stage.CLOSE_DAY), due.map { it.ring.stage }.filter { it == Stage.SAVE || it == Stage.CLOSE_DAY }.sorted())
    }

    @Test
    fun `a move takes everything along`() {
        val item = Item(id = 5, day = today, title = "Morning", minutes = 15, stop = Stop.STEPS, parts = listOf(Part("Water", 5), Part("Read", 10)), bigDay = 3)
        val copy = Rules.move(item, today.plusDays(1), Reason.TOO_TIRED, 1).copy
        assertEquals(Stop.STEPS, copy.stop)
        assertEquals(item.parts, copy.parts)
        assertEquals(3, copy.bigDay)
        assertEquals(item.parts.take(1), Rules.move(item, today.plusDays(1), Reason.TOO_TIRED, 1, minutes = 5).copy.parts)
    }
}
