package com.novapixelstudios.resolve.planner

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

enum class PaceState { AHEAD, ON_PACE, SLIPPING, LANDED }

/** One honest way to deal with a target that is slipping. */
sealed interface Way {
    val perWeek: Double
    val by: LocalDate

    /** Do more each week and land on time. */
    data class DoMore(override val perWeek: Double, override val by: LocalDate) : Way

    /** Keep going as now and land later. */
    data class TakeLonger(override val perWeek: Double, override val by: LocalDate) : Way

    /** Keep to the plan from now on and end with less. */
    data class AimLower(override val perWeek: Double, val amount: Double, override val by: LocalDate) : Way
}

/**
 * How a target is going.
 *
 * Needed per week = (target - done) / weeks left. Nothing cleverer than that, so anyone can check it.
 */
data class Pace(val amount: Double, val done: Double, val start: LocalDate, val end: LocalDate, val today: LocalDate) {
    private val totalDays = max(1, ChronoUnit.DAYS.between(start, end) + 1)

    /** Days that are over. Today still counts as time that is left. */
    private val goneDays = ChronoUnit.DAYS.between(start, today).coerceIn(0, totalDays)
    val weeks: Double = totalDays / 7.0
    val weeksGone: Double = goneDays / 7.0
    val weeksLeft: Double = (totalDays - goneDays) / 7.0

    val left: Double get() = max(0.0, amount - done)

    /** Where the plan says the number should be by now. */
    val expected: Double get() = amount * goneDays / totalDays
    val behind: Double get() = max(0.0, expected - done)

    /** Per week: what was planned, what really happens, and what it takes from here. */
    val planned: Double get() = amount / weeks
    val actual: Double get() = if (weeksGone > 0) done / weeksGone else planned
    val needed: Double get() = if (weeksLeft > 0) left / weeksLeft else Double.POSITIVE_INFINITY

    /** A target is only ahead or slipping once it is this far from the plan. */
    private val margin: Double get() = max(amount * MARGIN, PART)

    val state: PaceState
        get() = when {
            done >= amount -> PaceState.LANDED
            done - expected >= margin -> PaceState.AHEAD
            expected - done >= margin -> PaceState.SLIPPING
            else -> PaceState.ON_PACE
        }

    /** The three ways out, in numbers a person can plan with. Empty when there is nothing left to do. */
    fun ways(): List<Way> {
        if (left <= 0.0) return emptyList()
        val asNow = if (actual > 0) actual else planned
        val later = today.plusDays(ceil(left / asNow * 7 - TINY).toLong() - 1)
        val keep = steady(planned)
        val lower = done + floor(keep * floor(weeksLeft + TINY) + TINY)
        return buildList {
            if (weeksLeft > 0) add(Way.DoMore(atLeast(needed), end))
            if (later > end && later < end.plusYears(1)) add(Way.TakeLonger(asNow, later))
            if (weeksLeft >= 1 && lower < amount) add(Way.AimLower(keep, lower, end))
        }
    }

    companion object {
        /** Six percent of the target, and at least a third of one, so four case studies are not judged by a hair. */
        const val MARGIN = 0.06
        const val PART = 0.35
        private const val TINY = 1e-9

        /** Rounds a rate up to one people use: whole times a week, or once every so many weeks. */
        private fun atLeast(perWeek: Double): Double =
            if (perWeek > 1) ceil(perWeek - TINY) else 1 / max(1.0, floor(1 / perWeek + TINY))

        /** The nearest rate people use. */
        private fun steady(perWeek: Double): Double =
            if (perWeek >= 1) floor(perWeek + 0.5) else 1 / max(1.0, floor(1 / perWeek + 0.5))

        fun of(target: Target, done: Double, today: LocalDate) = Pace(target.amount, done, target.start, target.end, today)
    }
}
