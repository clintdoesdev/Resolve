package com.novapixelstudios.resolve.planner

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LadderTest {
    private val tuesday = LocalDate.of(2027, 2, 9)
    private val ladder = Ladder(Hours())
    private val item = Item(id = 1, day = tuesday, title = "Write case study 3", start = LocalTime.of(9, 0), minutes = 90, must = true)
    private fun at(h: Int, m: Int = 0): LocalDateTime = tuesday.atTime(h, m)
    private fun List<Ring>.plain() = map { it.stage to it.at.toLocalTime().toString() }

    @Test
    fun `quiet is one call`() =
        assertEquals(listOf(Stage.CALL to "09:00"), ladder.all(item.copy(level = Level.QUIET)).plain())

    @Test
    fun `firm is a heads-up and three calls`() = assertEquals(
        listOf(Stage.HEADS_UP to "08:50", Stage.CALL to "09:00", Stage.CALL_AGAIN to "09:03", Stage.THIRD_CALL to "09:06"),
        ladder.all(item.copy(level = Level.FIRM)).plain(),
    )

    @Test
    fun `relentless takes over at six minutes, three times, then reminds until closing time`() {
        val all = ladder.all(item.copy(level = Level.RELENTLESS))
        assertEquals(
            listOf(
                Stage.HEADS_UP to "08:50", Stage.CALL to "09:00", Stage.CALL_AGAIN to "09:03",
                Stage.FULL_ALARM to "09:06", Stage.FULL_ALARM to "09:13", Stage.FULL_ALARM to "09:20",
                Stage.REMINDER to "09:50", Stage.REMINDER to "10:20",
            ),
            all.take(8).plain(),
        )
        assertEquals(listOf(1, 2, 3), all.filter { it.stage == Stage.FULL_ALARM }.map { it.round })
        assertTrue(all.last().at < at(21))
        assertTrue(all.last().at >= at(20, 30))
    }

    @Test
    fun `only musts can be relentless`() = assertEquals(
        ladder.all(item.copy(level = Level.FIRM)).plain(),
        ladder.all(item.copy(level = Level.RELENTLESS, must = false)).plain(),
    )

    @Test
    fun `each step leads to the next one, and an answer ends it`() {
        val r = item.copy(level = Level.RELENTLESS)
        var now = at(7)
        var last: LocalDateTime? = null
        val seen = buildList {
            repeat(5) {
                val ring = ladder.next(r, now, last)!!
                add(ring.stage)
                now = ring.at
                last = ring.at
            }
        }
        assertEquals(listOf(Stage.HEADS_UP, Stage.CALL, Stage.CALL_AGAIN, Stage.FULL_ALARM, Stage.FULL_ALARM), seen)
        assertNull(ladder.next(Rules.start(r, 0), now, last))
        assertNull(ladder.next(Rules.done(r, 0), now, last))
        assertNull(ladder.next(Rules.drop(r, Reason.BLOCKED, 0), now, last))
    }

    @Test
    fun `ten more minutes starts the calls again without a heads-up`() {
        val later = Rules.putOff(item.copy(level = Level.RELENTLESS), at(9, 3))
        assertEquals(
            listOf(Stage.CALL to "09:13", Stage.CALL_AGAIN to "09:16", Stage.FULL_ALARM to "09:19"),
            ladder.all(later).take(3).plain(),
        )
    }

    @Test
    fun `a call that was missed while the phone was off rings as soon as it can`() {
        val ring = ladder.next(item, now = at(9, 40), lastRing = null)!!
        assertEquals(Stage.CALL, ring.stage)
        assertEquals(at(9, 40), ring.at)
        assertNull(ladder.next(item, now = at(9, 41), lastRing = at(9, 40)), "a firm item is not nagged after its third call")
        assertNull(ladder.next(item, now = at(9, 40).plusDays(1)), "yesterday is for the review, not for alarms")
        assertNull(ladder.next(item, now = at(9, 40), signed = at(9, 30)), "it had passed before the day was signed")
        assertEquals(Stage.CALL, ladder.next(item, now = at(9, 40), signed = at(6))?.stage)
    }

    @Test
    fun `nothing makes a sound in quiet hours or on a rest day`() {
        val night = ladder.all(item.copy(start = LocalTime.of(23, 0)))
        assertTrue(night.none { it.loud })
        val rest = Ladder(Hours(restDays = setOf(DayOfWeek.TUESDAY)))
        assertTrue(rest.all(item).none { it.loud })
        assertTrue(ladder.all(item, Day(tuesday, rest = true)).none { it.loud })
        assertTrue(ladder.all(item).all { it.loud })
    }

    @Test
    fun `days can end after midnight`() {
        val owl = Hours(wake = LocalTime.of(10, 0), sleep = LocalTime.of(2, 0), close = LocalTime.of(1, 0))
        assertTrue(owl.awakeAt(LocalTime.of(1, 30)))
        assertFalse(owl.awakeAt(LocalTime.of(4, 0)))
        assertEquals(16 * 60, owl.awakeMinutes)
        val ring = Ladder(owl).closeDay(Day(tuesday, signedAt = 1), listOf(item), at(23))
        assertEquals(tuesday.plusDays(1).atTime(1, 0), ring?.at)
    }

    @Test
    fun `time is up once, then every half hour`() {
        val running = Rules.start(item, 0)
        assertEquals(at(10, 30), ladder.timeUp(running, endsAt = at(10, 30), now = at(9))?.at)
        assertEquals(at(11, 0), ladder.timeUp(running, endsAt = at(10, 30), now = at(10, 30))?.at)
        assertEquals(at(11, 30), ladder.timeUp(running, endsAt = at(10, 30), now = at(11, 0))?.at)
        assertNull(ladder.timeUp(Rules.pause(running, 1), endsAt = at(10, 30), now = at(9)))
    }

    @Test
    fun `closing time asks again until nothing is open`() {
        val signed = Day(tuesday, signedAt = 1)
        assertEquals(at(21), ladder.closeDay(signed, listOf(item), at(12))?.at)
        assertEquals(at(21, 30), ladder.closeDay(signed, listOf(item), at(21))?.at)
        assertNull(ladder.closeDay(signed, listOf(item), at(22, 5)), "not after bedtime")
        assertNull(ladder.closeDay(signed, listOf(Rules.done(item, 1)), at(12)))
        assertNull(ladder.closeDay(Day(tuesday), listOf(item), at(12)), "an unsigned day has nothing to close")
    }

    @Test
    fun `mornings skip rest days and days that are signed`() {
        val none: (LocalDate) -> Boolean = { false }
        assertEquals(tuesday.plusDays(1).atTime(6, 0), ladder.morning(at(12), none, none)?.at)
        assertEquals(at(6), ladder.morning(at(5), none, none)?.at)
        assertEquals(tuesday.plusDays(2).atTime(6, 0), ladder.morning(at(12), none, { it == tuesday.plusDays(1) })?.at)
        assertEquals(false, ladder.morning(at(12), none, none)?.loud)
        assertEquals(true, Ladder(Hours(), wakeAlarm = true).morning(at(12), none, none)?.loud)
    }

    @Test
    fun `the wake-up alarm rings three times until someone is up`() {
        val alarm = Ladder(Hours(), wakeAlarm = true)
        val none: (LocalDate) -> Boolean = { false }
        val signed: (LocalDate) -> Boolean = { it == tuesday }
        val rounds = generateSequence(alarm.morning(at(5), signed, none, none)) { alarm.morning(it.at, signed, none, none) }.take(4).toList()
        assertEquals(listOf(at(6), at(6, 7), at(6, 14), tuesday.plusDays(1).atTime(6, 0)), rounds.map { it.at })
        assertEquals(listOf(1, 2, 3, 1), rounds.map { it.round })
        assertEquals(tuesday.plusDays(1).atTime(6, 0), alarm.morning(at(6), signed, none, signed)?.at, "whoever is up is left alone")
        assertEquals(tuesday.plusDays(1).atTime(6, 0), alarm.morning(at(5), none, signed, none)?.at, "a rest day stays quiet")
    }

    @Test
    fun `a day signed at night still begins with the wake-up alarm`() {
        fun plan(signed: LocalDateTime, up: LocalDate? = null) =
            Plan(wakeAlarm = true, up = up, days = listOf(Day(tuesday, signedAt = signed.toEpochSecond(ZoneOffset.UTC))))
        fun wakes(plan: Plan) = plan.next(at(5), { LocalDateTime.ofEpochSecond(it, 0, ZoneOffset.UTC) }).single { it.ring.stage == Stage.WAKE }.ring.at.toLocalDate()
        assertEquals(tuesday, wakes(plan(at(0, 20))))
        assertEquals(tuesday.plusDays(1), wakes(plan(at(6, 1))))
        assertEquals(tuesday.plusDays(1), wakes(plan(at(0, 20), up = tuesday)))
    }

    @Test
    fun `a round climbs to full volume by the fourth ring`() =
        assertEquals(listOf(.5f, .7f, .85f, 1f, 1f, 1f), List(Ladder.RINGS) { Ladder.gain(it) })
}
