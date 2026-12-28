package com.novapixelstudios.resolve.planner

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** One date: how much time it has, and when it was signed and closed. */
data class Day(
    val date: LocalDate,
    val freeMinutes: Int = 360,
    val signedAt: Long? = null,
    val closedAt: Long? = null,
    /** A rest day that was planned for this date only. Weekly rest days live in [Hours]. */
    val rest: Boolean = false,
) {
    val signed: Boolean get() = signedAt != null
    val closed: Boolean get() = closedAt != null
}

/** The shape of every day: when it starts, closes and goes quiet. */
data class Hours(
    val wake: LocalTime = LocalTime.of(6, 0),
    val sleep: LocalTime = LocalTime.of(22, 30),
    val close: LocalTime = LocalTime.of(21, 0),
    val restDays: Set<DayOfWeek> = emptySet(),
) {
    /** Minutes awake. Works for people who go to bed after midnight too. */
    val awakeMinutes: Int get() = Math.floorMod(sleep.toSecondOfDay() / 60 - wake.toSecondOfDay() / 60, 24 * 60)

    fun awakeAt(time: LocalTime): Boolean =
        if (wake < sleep) time >= wake && time < sleep else time >= wake || time < sleep

    /** Sounds are only allowed while awake, and never on a rest day. */
    fun loudAt(at: LocalDateTime, day: Day? = null): Boolean = awakeAt(at.toLocalTime()) && !restsOn(at.toLocalDate(), day)

    fun restsOn(date: LocalDate, day: Day? = null): Boolean = date.dayOfWeek in restDays || (day?.date == date && day.rest)
}

/** How a day ended, as the record shows it. */
enum class DayEnd { AHEAD, TODAY, RESOLVED, REST, LEFT_OPEN, NOT_SIGNED }

/** One dot in the record. */
data class DayMark(val date: LocalDate, val end: DayEnd, val open: Int = 0)
