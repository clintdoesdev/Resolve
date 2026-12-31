package com.novapixelstudios.resolve.planner

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** One step on the alert ladder. */
enum class Stage {
    WAKE, HEADS_UP, CALL, CALL_AGAIN, THIRD_CALL, FULL_ALARM, REMINDER, NEXT_PART, TIME_UP, SAVE, CLOSE_DAY, TEST;

    /** These take over the screen. */
    val takesOver: Boolean get() = this == FULL_ALARM || this == WAKE || this == TEST
}

/** One alert that is due. [itemId] is null for alerts about the day itself. */
data class Ring(
    val itemId: Long?,
    val stage: Stage,
    val at: LocalDateTime,
    /** False in quiet hours and on rest days: it is shown, but makes no sound. */
    val loud: Boolean = true,
    /** Which of the three rounds, for a full alarm. */
    val round: Int = 1,
)

/**
 * Decides what rings next.
 *
 * Only the next step of each item is ever scheduled. When it fires, the one after it is worked out from scratch,
 * so a change to the plan can never leave an old alarm behind.
 */
class Ladder(private val hours: Hours, private val wakeAlarm: Boolean = false) {

    /**
     * The next alert for [item] after [now]. [lastRing] is when it last rang, if it did, and [signed] is when its day was
     * signed: a time that had passed before the signature was never missed.
     */
    fun next(item: Item, now: LocalDateTime, lastRing: LocalDateTime? = null, day: Day? = null, signed: LocalDateTime? = null): Ring? =
        when (item.state) {
            State.OPEN -> nextCall(item, now, lastRing, day, signed)
            State.RUNNING, State.DONE, State.MOVED, State.DROPPED -> null
        }

    private fun nextCall(item: Item, now: LocalDateTime, lastRing: LocalDateTime?, day: Day?, signed: LocalDateTime?): Ring? {
        val base = base(item) ?: return null
        val silentSoFar = lastRing == null || lastRing < base.minusMinutes(EARLY)
        // The phone was off, or the app was stopped, when this was due. Say so now, not at the next step.
        if (base <= now && silentSoFar && now.toLocalDate() == item.day && (signed == null || signed <= base)) {
            return ring(item, Stage.CALL, now, day)
        }
        return steps(item, base).firstOrNull { it.second > now }?.let { (stage, at, round) -> ring(item, stage, at, day, round) }
    }

    /** Every alert the item would get if nobody ever answered. */
    fun all(item: Item, day: Day? = null): List<Ring> =
        base(item)?.let { base -> steps(item, base).map { (stage, at, round) -> ring(item, stage, at, day, round) }.toList() }.orEmpty()

    private fun base(item: Item): LocalDateTime? = item.callAt ?: item.start?.let { item.day.atTime(it) }

    private fun steps(item: Item, base: LocalDateTime): Sequence<Triple<Stage, LocalDateTime, Int>> = sequence {
        val level = Rules.levelOf(item)
        val putOff = item.callAt != null
        if (level != Level.QUIET && !putOff) yield(Triple(Stage.HEADS_UP, base.minusMinutes(EARLY), 1))
        yield(Triple(Stage.CALL, base, 1))
        if (level == Level.QUIET) return@sequence
        yield(Triple(Stage.CALL_AGAIN, base.plusMinutes(AGAIN), 1))
        if (level == Level.FIRM) {
            yield(Triple(Stage.THIRD_CALL, base.plusMinutes(THIRD), 1))
            return@sequence
        }
        for (round in 1..ROUNDS) yield(Triple(Stage.FULL_ALARM, base.plusMinutes(THIRD + (round - 1) * (ROUND + GAP)), round))
        var at = base.plusMinutes(THIRD + (ROUNDS - 1) * (ROUND + GAP) + REMIND)
        val end = closing(item)
        while (at < end) {
            yield(Triple(Stage.REMINDER, at, 1))
            at = at.plusMinutes(REMIND)
        }
    }

    private fun ring(item: Item, stage: Stage, at: LocalDateTime, day: Day?, round: Int = 1) =
        Ring(item.id, stage, at, loud = hours.loudAt(at, day), round = round)

    /** Closing time on the day of [item]. After midnight, for people who close late. */
    private fun closing(item: Item): LocalDateTime = closing(item.day.atStartOfDay())

    private fun closing(day: LocalDateTime): LocalDateTime {
        val close = day.toLocalDate().atTime(hours.close)
        return if (hours.close < hours.wake) close.plusDays(1) else close
    }

    /** Rings when the planned minutes of a running item have passed, then every half hour until closing time. */
    fun timeUp(item: Item, endsAt: LocalDateTime, now: LocalDateTime, day: Day? = null): Ring? {
        if (item.state != State.RUNNING || item.paused) return null
        if (endsAt > now) return ring(item, Stage.TIME_UP, endsAt, day)
        val late = ChronoUnit.MINUTES.between(endsAt, now)
        val at = endsAt.plusMinutes((late / REMIND + 1) * REMIND)
        return if (at < closing(item)) ring(item, Stage.TIME_UP, at, day) else null
    }

    /** Says that the next part of a routine begins. The end of the last one is [timeUp]. */
    fun nextPart(item: Item, nowMs: Long, localAt: (Long) -> LocalDateTime, day: Day? = null): Ring? {
        if (item.state != State.RUNNING || item.paused) return null
        val spot = item.spot(nowMs)?.takeIf { it.index < item.parts.lastIndex } ?: return null
        return ring(item, Stage.NEXT_PART, localAt(nowMs + spot.leftMs), day)
    }

    /** At closing time, then every half hour while awake, until nothing is open. */
    fun closeDay(day: Day, items: List<Item>, now: LocalDateTime): Ring? {
        if (!day.signed || day.closed || Rules.canClose(items)) return null
        var at = closing(day.date.atStartOfDay())
        while (at <= now) at = at.plusMinutes(REMIND)
        return if (hours.awakeAt(at.toLocalTime()) && at < day.date.plusDays(1).atTime(hours.wake)) {
            Ring(null, Stage.CLOSE_DAY, at, loud = hours.loudAt(at, day))
        } else {
            null
        }
    }

    /**
     * Half an hour before closing time, once, when a chain of [run] days would end tonight. A short chain is not worth it,
     * and one that a spare link would hold is not in danger: the caller passes 0 for that.
     */
    fun save(day: Day, items: List<Item>, now: LocalDateTime, run: Int): Ring? {
        if (run < WORTH_SAVING || day.closed || hours.restsOn(day.date, day) || (day.signed && Rules.canClose(items))) return null
        val at = closing(day.date.atStartOfDay()).minusMinutes(REMIND)
        return if (at > now && hours.awakeAt(at.toLocalTime())) Ring(null, Stage.SAVE, at, loud = hours.loudAt(at, day)) else null
    }

    /**
     * The first alert of a morning. Without the wake-up alarm it is a quiet note to sign the day, for a day that is not signed.
     * With it, it is a real alarm in three rounds, until someone is up: a day that was signed after midnight still has to begin.
     */
    fun morning(now: LocalDateTime, isSigned: (LocalDate) -> Boolean, isRest: (LocalDate) -> Boolean, isUp: (LocalDate) -> Boolean = isSigned): Ring? {
        for (ahead in 0L..7L) {
            val date = now.toLocalDate().plusDays(ahead)
            val at = date.atTime(hours.wake)
            if (isRest(date)) continue
            if (!wakeAlarm) {
                if (at <= now || isSigned(date)) continue
                return Ring(null, Stage.WAKE, at, loud = false)
            }
            if (isUp(date)) continue
            for (round in 1..ROUNDS) at.plusMinutes((round - 1) * (ROUND + GAP)).let { if (it > now) return Ring(null, Stage.WAKE, it, loud = true, round = round) }
        }
        return null
    }

    companion object {
        /** Minutes before the start for a heads-up. */
        const val EARLY = 10L

        /** Minutes after the start for the second and the last call. */
        const val AGAIN = 3L
        const val THIRD = 6L

        /** A full alarm rings for two minutes, three times, five minutes apart. */
        const val ROUNDS = 3
        const val ROUND = 2L
        const val GAP = 5L
        const val REMIND = 30L

        /** Days in a row before an evening alert is worth it. */
        const val WORTH_SAVING = 3

        /** Six rings in a round: twelve seconds of sound and ten of rest. The volume climbs with each. */
        const val RINGS = 6
        const val RING_MS = 12_000L
        const val REST_MS = 10_000L
        val GAIN = floatArrayOf(.5f, .7f, .85f, 1f)

        fun gain(ring: Int): Float = GAIN[ring.coerceIn(0, GAIN.lastIndex)]

        /** The time between two calls, in words the lock screen can show. */
        fun lateBy(item: Item, now: LocalDateTime): Long {
            val base = item.start?.let { item.day.atTime(it) } ?: return 0
            return ChronoUnit.MINUTES.between(base, now).coerceAtLeast(0)
        }

        /** True when [time] is one the ladder can use. */
        fun rounded(time: LocalTime): LocalTime = time.withSecond(0).withNano(0)
    }
}
