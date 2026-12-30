package com.novapixelstudios.resolve.planner

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min

/** A target and its steps after one of the three ways out was picked. */
data class Replanned(val target: Target, val steps: List<Step>)

/**
 * Turns a [Way] into a changed plan, so that picking one is all there is to do.
 *
 * Steps that repeat get more or fewer days a week. Steps that end get new dates, spread evenly over the time that is left.
 */
object Replan {
    /** [perTime] is what one session usually adds, for targets that count a logged number. */
    fun apply(way: Way, target: Target, steps: List<Step>, done: Double, today: LocalDate, perTime: Double? = null, rest: Set<DayOfWeek> = emptySet()): Replanned {
        val next = when (way) {
            is Way.DoMore -> target
            is Way.TakeLonger -> target.copy(end = way.by)
            is Way.AimLower -> target.copy(amount = way.amount, title = if (target.title == Say.amount(target.amount, target.unit)) Say.amount(way.amount, target.unit) else target.title)
        }
        val live = steps.filter { !it.stopped && !it.finished }
        val ending = live.filter { it.counts == Counts.WHEN_FINISHED }.sortedWith(compareBy({ it.due ?: LocalDate.MAX }, { it.id }))
        val repeating = live.filter { it.counts != Counts.WHEN_FINISHED && it.days.isNotEmpty() }
        val changed = HashMap<Long, Step>()

        val left = ceil((next.amount - done).coerceAtLeast(0.0)).toInt()
        spread(ending.take(left), today, next.end).forEach { changed[it.id] = it }
        ending.drop(left).forEach { changed[it.id] = it.copy(due = null) }

        if (way !is Way.TakeLonger && repeating.isNotEmpty()) {
            val each = if (repeating.any { it.counts == Counts.LOGGED_NUMBER }) perTime else 1.0
            if (each != null && each > 0) times(repeating, ceil(way.perWeek / each - 1e-9).toInt().coerceIn(1, 7 * repeating.size), rest).forEach { changed[it.id] = it }
        }
        return Replanned(next, steps.map { changed[it.id] ?: it })
    }

    /** Dates for steps that end, evenly spaced, with the last one on the last day. */
    private fun spread(steps: List<Step>, today: LocalDate, end: LocalDate): List<Step> {
        val days = ChronoUnit.DAYS.between(today, end).coerceAtLeast(0)
        return steps.mapIndexed { i, step -> step.copy(due = today.plusDays(days * (i + 1) / steps.size)) }
    }

    /** Makes [steps] run [want] times a week together. */
    internal fun times(steps: List<Step>, want: Int, rest: Set<DayOfWeek>): List<Step> {
        val days = steps.associateTo(LinkedHashMap()) { it.id to it.days }
        fun total() = days.values.sumOf { it.size }
        while (total() < want) {
            val (id, on) = days.entries.filter { it.value.size < 7 }.maxByOrNull { it.value.size } ?: break
            days[id] = on + freest(on, days.values.flatten().toSet(), rest)
        }
        while (total() > want) {
            val (id, on) = days.entries.maxByOrNull { it.value.size } ?: break
            if (on.size <= 1) break
            days[id] = on - on.minByOrNull { day -> on.filter { it != day }.minOf { apart(it, day) } * 10 + (7 - day.value) }!!
        }
        return steps.map { it.copy(days = days.getValue(it.id)) }
    }

    /** The day that is furthest from the days already used. Rest days come last. */
    private fun freest(mine: Set<DayOfWeek>, used: Set<DayOfWeek>, rest: Set<DayOfWeek>): DayOfWeek =
        DayOfWeek.entries.filter { it !in mine }.minWith(
            compareBy<DayOfWeek> { it in rest }.thenBy { it in used }
                .thenBy { day -> -(mine.minOfOrNull { apart(it, day) } ?: 0) }
                .thenBy { day -> -mine.sumOf { apart(it, day) } }
                .thenBy { it.value },
        )

    /** Days between two weekdays, the short way round. */
    private fun apart(a: DayOfWeek, b: DayOfWeek): Int = abs(a.value - b.value).let { min(it, 7 - it) }
}
