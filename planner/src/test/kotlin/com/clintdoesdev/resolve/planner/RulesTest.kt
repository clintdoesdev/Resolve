package com.clintdoesdev.resolve.planner

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RulesTest {
    private val tuesday = LocalDate.of(2027, 2, 9)
    private val nine = LocalTime.of(9, 0)
    private val item = Item(id = 1, day = tuesday, title = "Write case study 3", start = nine, minutes = 90, must = true)
    private val day = Day(tuesday, freeMinutes = 360)
    private fun min(n: Int) = n * Item.MINUTE

    // Rule 1: always in exactly one state

    @Test
    fun `an open item can be answered in three ways, once`() {
        val answers = listOf<(Item) -> Item>(
            { Rules.done(it, 5) },
            { Rules.drop(it, Reason.BLOCKED, 5) },
            { Rules.move(it, tuesday.plusDays(1), Reason.TOO_TIRED, 5).old },
        )
        for (first in answers) {
            val answered = first(item)
            assertTrue(answered.state.answered)
            for (second in answers) assertFailsWith<RuleBroken> { second(answered) }
            assertFailsWith<RuleBroken> { Rules.start(answered, 6) }
        }
    }

    @Test
    fun `a running item counts only the time it was worked on`() {
        var it = Rules.start(item, min(0))
        assertEquals(State.RUNNING, it.state)
        it = Rules.pause(it, min(20))
        assertNull(it.endsAt, "a paused timer has no end")
        assertEquals(min(70), it.leftMs(min(50)), "time does not pass while paused")
        it = Rules.resume(it, min(50))
        assertEquals(min(120), it.endsAt)
        it = Rules.extend(it, 15)
        assertEquals(min(135), it.endsAt)
        val done = Rules.done(it, min(140))
        assertEquals(110, done.tookMinutes)
        assertEquals(State.DONE, done.state)
    }

    @Test
    fun `a new time and a new length move the timer along`() {
        fun ms(at: LocalDateTime) = at.toEpochSecond(java.time.ZoneOffset.UTC) * 1000
        fun edit(old: Item, new: Item, now: LocalDateTime) = Rules.edit(old, new, now, ::ms)
        val now = tuesday.atTime(9, 3)
        val on = Rules.extend(Rules.start(item, ms(tuesday.atTime(9, 1))), 15)

        val later = edit(on, on.copy(start = LocalTime.of(23, 55)), now)
        assertEquals(State.OPEN, later.state)
        assertNull(later.startedAt)
        assertEquals(tuesday.atTime(23, 55), Ladder(Hours()).all(later).first { it.stage == Stage.CALL }.at)
        assertEquals(State.OPEN, edit(on, on.copy(day = tuesday.plusDays(1)), now).state)

        val earlier = edit(on, on.copy(start = LocalTime.of(8, 30)), now)
        assertEquals(State.RUNNING, earlier.state)
        assertEquals(ms(tuesday.atTime(8, 30)), earlier.startedAt)

        assertEquals(on, edit(on, on, now))
        assertEquals(on.startedAt, edit(on, on.copy(title = "Other words"), now).startedAt)
        assertEquals(ms(tuesday.atTime(9, 46)), edit(on, on.copy(minutes = 45), now).endsAt, "the new length is the whole length")
        // The page was opened before it was started.
        assertEquals(on.copy(title = "Other words"), edit(on, item.copy(title = "Other words"), now))
        assertFailsWith<RuleBroken> { edit(Rules.done(on, ms(now)), item, now) }
    }

    @Test
    fun `without a length the timer counts up and never says that time is over`() {
        val on = Rules.start(item.copy(minutes = 0), min(0))
        assertTrue(on.endless)
        assertNull(on.endsAt)
        assertEquals(min(40), on.workedMs(min(40)))
        assertFailsWith<RuleBroken> { Rules.extend(on, 15) }
        val plan = Plan(items = listOf(on), days = listOf(Day(tuesday, signedAt = 1)))
        assertTrue(plan.next(tuesday.atTime(12, 0), { LocalDateTime.of(2027, 2, 9, 9, 0) }).none { it.ring.stage == Stage.TIME_UP })
        assertEquals(40, Rules.done(on, min(40)).tookMinutes)
        val stuck = item.copy(minutes = 0, moves = 3)
        assertFailsWith<RuleBroken> { Rules.move(stuck, tuesday.plusDays(1), Reason.TOO_BIG, 5) }
        assertEquals(0, Rules.move(stuck, tuesday.plusDays(1), Reason.TOO_BIG, 5, minutes = 5).copy.moves, "a length makes it smaller")
    }

    @Test
    fun `a start that came too early can be taken back`() {
        assertTrue(item.early(tuesday.atTime(7, 0)))
        assertFalse(item.early(tuesday.atTime(8, 50)))
        assertFalse(item.early(tuesday.atTime(9, 10)))
        val on = Rules.start(item, 5)
        assertEquals(item, Rules.wait(on, tuesday.atTime(7, 0)))
        assertFailsWith<RuleBroken> { Rules.wait(on, tuesday.atTime(9, 10)) }
        assertFailsWith<RuleBroken> { Rules.wait(item, tuesday.atTime(7, 0)) }
    }

    @Test
    fun `ten more minutes works twice`() {
        val now = LocalDateTime.of(2027, 2, 9, 9, 3, 40)
        val once = Rules.putOff(item, now)
        assertEquals(LocalDateTime.of(2027, 2, 9, 9, 13), once.callAt)
        val twice = Rules.putOff(once, now.plusMinutes(10))
        assertFalse(Rules.canPutOff(twice))
        assertFailsWith<RuleBroken> { Rules.putOff(twice, now.plusMinutes(20)) }
    }

    @Test
    fun `a wrong tap can be taken back`() {
        assertEquals(item, Rules.undo(Rules.drop(item, Reason.FORGOT, 9)))
        val running = Rules.start(item, 0)
        val back = Rules.undo(Rules.done(running, min(10)))
        assertEquals(State.RUNNING, back.state)
        assertTrue(back.paused, "it waits until you go on")
        assertEquals(min(10), back.workedMs(min(60)))
    }

    // Rule 2: nothing can be deleted from a signed day

    @Test
    fun `items can only be taken off a day that is not signed`() {
        Rules.checkRemove(day, item)
        val signed = Rules.sign(day, listOf(item), now = 1)
        assertFalse(Rules.canRemove(signed))
        assertFailsWith<RuleBroken> { Rules.checkRemove(signed, item) }
    }

    // Rule 3: a day closes only when nothing on it is open

    @Test
    fun `a day with something open can not close`() {
        val signed = Rules.sign(day, listOf(item), now = 1)
        assertFailsWith<RuleBroken> { Rules.close(signed, listOf(item), 2) }
        assertFailsWith<RuleBroken> { Rules.close(signed, listOf(Rules.start(item, 1)), 2) }
        assertTrue(Rules.close(signed, listOf(Rules.done(item, 2)), 3).closed)
        assertFailsWith<RuleBroken>("a day is signed first") { Rules.close(day, emptyList(), 3) }
    }

    // Rule 4: a move makes a new item and is counted

    @Test
    fun `a moved item leaves a copy on the new day and adds one to its count`() {
        val (old, copy) = Rules.move(item.copy(moves = 1), tuesday.plusDays(1), Reason.OUT_OF_TIME, 7)
        assertEquals(State.MOVED, old.state)
        assertEquals(Reason.OUT_OF_TIME, old.reason)
        assertEquals(1, old.moves, "the old one keeps its own count")
        assertEquals(2, copy.moves)
        assertEquals(old.id, copy.movedFrom)
        assertEquals(tuesday.plusDays(1), copy.day)
        assertEquals(State.OPEN, copy.state)
        assertFalse(copy.must, "musts are picked again every morning")
        assertFailsWith<RuleBroken> { Rules.move(item, tuesday, Reason.FORGOT, 7) }
    }

    @Test
    fun `after three moves it has to shrink or go`() {
        val tired = item.copy(moves = 3)
        assertTrue(Rules.mustShrink(tired))
        assertFailsWith<RuleBroken> { Rules.move(tired, tuesday.plusDays(1), Reason.OUT_OF_TIME, 7) }
        val (_, copy) = Rules.move(tired, tuesday.plusDays(1), Reason.TOO_BIG, 7, minutes = 45)
        assertEquals(45, copy.minutes)
        assertEquals(0, copy.moves, "a smaller promise is a new one")
        assertEquals(State.DROPPED, Rules.drop(tired, Reason.TOO_BIG, 7).state)
    }

    // Signing

    @Test
    fun `signing needs a plan that can work`() {
        val musts = List(4) { item.copy(id = it.toLong(), minutes = 10) }
        assertEquals(listOf<Problem>(Problem.NothingPlanned), Rules.problems(emptyList(), 360))
        assertEquals(listOf<Problem>(Problem.TooManyMusts), Rules.problems(musts, 360))
        val noTime = item.copy(start = null)
        assertEquals(listOf<Problem>(Problem.MustNeedsTime(noTime)), Rules.problems(listOf(noTime), 360))
        assertFailsWith<RuleBroken> { Rules.sign(day, musts, 1) }
    }

    @Test
    fun `too much can be signed only when it is accepted`() {
        val long = listOf(item.copy(minutes = 400))
        assertEquals(listOf<Problem>(Problem.TooMuch(40)), Rules.problems(long, 360))
        assertFailsWith<RuleBroken> { Rules.sign(day, long, 1) }
        assertTrue(Rules.sign(day, long, 1, acceptTooMuch = true).signed)
        assertFailsWith<RuleBroken> { Rules.sign(day.copy(signedAt = 1), listOf(item), 2) }
    }

    @Test
    fun `a rough day keeps what runs, then musts, then the rest by time`() {
        val list = listOf(
            item.copy(id = 1, must = false, start = LocalTime.of(8, 0)),
            item.copy(id = 2, must = true, start = LocalTime.of(19, 0)),
            item.copy(id = 3, must = false, start = null),
            item.copy(id = 4, must = false, start = LocalTime.of(16, 0), state = State.RUNNING),
            item.copy(id = 5, state = State.DONE),
        )
        assertEquals(listOf(4L, 2, 1, 3), Rules.keepOrder(list).map { it.id })
    }

    @Test
    fun `rest is planned before the day starts`() {
        assertTrue(Rules.canRest(tuesday.plusDays(1), today = tuesday))
        assertFalse(Rules.canRest(tuesday, today = tuesday))
    }
}
