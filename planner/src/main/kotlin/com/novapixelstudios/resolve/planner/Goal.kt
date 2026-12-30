package com.novapixelstudios.resolve.planner

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** A goal for the year, with the one line that says why it matters. */
data class Goal(
    val id: Long = 0,
    val title: String,
    val why: String = "",
    val year: Int,
    val state: GoalState = GoalState.ACTIVE,
    /** The file with the user's own voice, saying why. */
    val voice: String? = null,
)

enum class GoalState { ACTIVE, LANDED, RELEASED }

/** One goal's number for one quarter. */
data class Target(
    val id: Long = 0,
    val goalId: Long,
    val title: String,
    val amount: Double,
    val unit: String,
    val quarter: Quarter,
    val start: LocalDate = quarter.start,
    val end: LocalDate = quarter.end,
    val state: TargetState = TargetState.ACTIVE,
)

enum class TargetState { ACTIVE, LANDED, ROLLED_OVER, RELEASED }

/** What makes a target's number go up. */
enum class Counts {
    /** One for every time the step is done, like a run. */
    EACH_TIME,

    /** The number that was logged, like pages or kilometres. */
    LOGGED_NUMBER,

    /** One when the step is finished for good, like a case study. */
    WHEN_FINISHED,
}

/** The action that repeats. A step without a target is just something that repeats, like replying to clients. */
data class Step(
    val id: Long = 0,
    val targetId: Long? = null,
    val title: String,
    val minutes: Int = 30,
    val days: Set<DayOfWeek> = emptySet(),
    val start: LocalTime? = null,
    val must: Boolean = false,
    val level: Level = Level.FIRM,
    val proof: ProofKind = ProofKind.NONE,
    val proofUnit: String? = null,
    val counts: Counts = Counts.EACH_TIME,
    val from: LocalDate,
    /** The day it has to be finished by, for steps that end. */
    val due: LocalDate? = null,
    val finishedOn: LocalDate? = null,
    val stopped: Boolean = false,
    val stop: Stop = Stop.SWIPE,
    val parts: List<Part> = emptyList(),
) {
    val finished: Boolean get() = finishedOn != null

    fun runsOn(date: LocalDate): Boolean =
        !stopped && !finished && date >= from && (date.dayOfWeek in days || date == due)
}

/** Three months of a year. */
data class Quarter(val year: Int, val number: Int) : Comparable<Quarter> {
    init {
        require(number in 1..4) { "A year has four quarters" }
    }

    val start: LocalDate get() = LocalDate.of(year, number * 3 - 2, 1)
    val end: LocalDate get() = start.plusMonths(3).minusDays(1)
    val days: Int get() = start.until(end.plusDays(1), ChronoUnit.DAYS).toInt()
    val next: Quarter get() = if (number == 4) Quarter(year + 1, 1) else Quarter(year, number + 1)
    val before: Quarter get() = if (number == 1) Quarter(year - 1, 4) else Quarter(year, number - 1)
    val name: String get() = "Q$number"

    /** Quarters are reviewed in their last seven days. */
    fun closingOn(date: LocalDate): Boolean = date in end.minusDays(6)..end

    override fun compareTo(other: Quarter): Int = compareValuesBy(this, other, Quarter::year, Quarter::number)

    companion object {
        fun of(date: LocalDate) = Quarter(date.year, (date.monthValue + 2) / 3)
    }
}
