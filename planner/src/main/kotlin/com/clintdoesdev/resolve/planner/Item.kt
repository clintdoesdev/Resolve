package com.clintdoesdev.resolve.planner

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Where one item stands. An item is always in exactly one of these. */
enum class State {
    OPEN, RUNNING, DONE, MOVED, DROPPED;

    /** Done, moved and dropped are answers. Open and running still need one. */
    val answered: Boolean get() = this == DONE || this == MOVED || this == DROPPED
}

/** What happens when an item is ignored. */
enum class Level { QUIET, FIRM, RELENTLESS }

/** What it takes to end a full alarm. */
enum class Stop { SWIPE, STEPS, CODE, PHOTO }

/** Why something was moved or dropped. */
enum class Reason { OUT_OF_TIME, TOO_TIRED, BLOCKED, TOO_BIG, FORGOT, NOT_NEEDED, ROUGH_DAY }

/** What shows that a must was done. */
enum class ProofKind { NONE, NUMBER, NOTE, PHOTO }

/** How it felt to do it. */
enum class Feel { EASY, RIGHT, HARD }

/** The date of items that have no date yet. */
val SOMEDAY: LocalDate = LocalDate.of(9999, 1, 1)

/**
 * One thing on one day.
 *
 * Planned times are local ([start], [callAt]), so 09:00 stays 09:00 when the phone changes time zone.
 * Things that happened are moments in epoch milliseconds ([startedAt], [answeredAt]).
 */
data class Item(
    val id: Long = 0,
    val day: LocalDate,
    val title: String,
    val start: LocalTime? = null,
    /** How long it is meant to take. 0 when nobody said: then the timer counts up, and never says that time is over. */
    val minutes: Int = 30,
    val must: Boolean = false,
    val level: Level = Level.FIRM,
    val state: State = State.OPEN,
    val reason: Reason? = null,
    /** How many times this has been moved so far, across all its copies. */
    val moves: Int = 0,
    val stepId: Long? = null,
    /** The item this one was moved from, and the one it was moved to. */
    val movedFrom: Long? = null,
    val movedTo: Long? = null,
    /** How many times "10 min" was used, and when the calls start again because of it. */
    val laters: Int = 0,
    val callAt: LocalDateTime? = null,
    val startedAt: Long? = null,
    val pausedAt: Long? = null,
    /** Time spent paused so far, and minutes added while running. */
    val pausedMs: Long = 0,
    val addedMinutes: Int = 0,
    val answeredAt: Long? = null,
    /** Minutes it really took, once done. */
    val tookMinutes: Int? = null,
    val stop: Stop = Stop.SWIPE,
    /** The small things it is made of, when it is a routine. */
    val parts: List<Part> = emptyList(),
    /** The big day this prepares for. */
    val bigDay: Long? = null,
) {
    val plannedMs: Long get() = (if (parts.isEmpty()) minutes * MINUTE else Routine.ms(parts)) + addedMinutes * MINUTE
    val paused: Boolean get() = pausedAt != null

    /** True when no length was set, so there is nothing to count down from. */
    val endless: Boolean get() = plannedMs <= 0

    /** How long it has been worked on, without the pauses. */
    fun workedMs(now: Long): Long = startedAt?.let { ((pausedAt ?: now) - it - pausedMs).coerceAtLeast(0) } ?: 0

    fun leftMs(now: Long): Long = (plannedMs - workedMs(now)).coerceAtLeast(0)

    /** The part of a routine that is on at [now], or null when it has none, or all of them are over. */
    fun spot(now: Long): Spot? = if (parts.isEmpty() || startedAt == null) null else Routine.at(parts, workedMs(now))

    /** When the planned time runs out, or null while it is not counting. */
    val endsAt: Long? get() = if (state == State.RUNNING && pausedAt == null && !endless) startedAt?.let { it + pausedMs + plannedMs } else null

    /** True while its planned time is still to come. */
    fun ahead(now: LocalDateTime): Boolean = start?.let { day.atTime(it) > now } ?: (day > now.toLocalDate())

    /** True when starting it now would be well before its time, so it is worth a question. */
    fun early(now: LocalDateTime): Boolean = state == State.OPEN && start != null && ahead(now.plusMinutes(SOON))

    /** True while there is nothing to say about it yet: its time, or the ten minutes it was put off for, is still to come. */
    fun waits(now: LocalDateTime): Boolean = state == State.OPEN &&
        (callAt?.let { it > now } ?: start?.let { day.atTime(it).minusMinutes(Ladder.EARLY) > now } ?: true)

    companion object {
        const val MINUTE = 60_000L
        private const val SOON = 15L
    }
}

/** What was kept as proof of one item. */
data class Proof(
    val itemId: Long,
    val number: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    val photo: String? = null,
    val feel: Feel? = null,
)
