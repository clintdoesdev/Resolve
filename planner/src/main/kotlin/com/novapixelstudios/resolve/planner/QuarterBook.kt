package com.novapixelstudios.resolve.planner

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** How a quarter went, one week after another. */
data class QuarterBook(val quarter: Quarter, val resolved: Int, val days: Int, val weeks: List<Part>) {
    /** One of the thirteen weeks. The last one takes the day that is left over, or is a day short. */
    data class Part(val from: LocalDate, val days: Int, val resolved: Int, val rest: Int)

    val rest: Int get() = weeks.sumOf { it.rest }

    companion object {
        const val WEEKS = 13

        fun of(quarter: Quarter, history: History): QuarterBook {
            fun count(from: LocalDate, to: LocalDate, end: DayEnd) = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.count { history.ends[it] == end }
            val weeks = List(WEEKS) { i ->
                val from = quarter.start.plusWeeks(i.toLong())
                val to = if (i == WEEKS - 1) quarter.end else from.plusDays(6)
                Part(from, ChronoUnit.DAYS.between(from, to).toInt() + 1, count(from, to, DayEnd.RESOLVED), count(from, to, DayEnd.REST))
            }
            return QuarterBook(quarter, weeks.sumOf { it.resolved }, history.total(quarter.start, quarter.end).days, weeks)
        }
    }
}

/**
 * What a number for a quarter asks for in every week that is left of it.
 *
 * [steps] are the steps the way they would have to run, and [minutes] is what they take in one week. [each] is how much one
 * session has to add, for a number that is logged.
 */
data class Ask(val target: Target, val steps: List<Step>, val perWeek: Double, val minutes: Int, val each: Double?) {
    companion object {
        /**
         * The same target with [amount]. A number that stays as it is leaves the steps alone. A bigger one adds the days it
         * takes, and a smaller one gives some back, but never so many that it could not be reached.
         */
        fun of(target: Target, steps: List<Step>, amount: Double, done: Double, today: LocalDate, perTime: Double? = null, rest: Set<DayOfWeek> = emptySet()): Ask {
            val from = maxOf(target.start, today)
            val weeks = max(1.0, ChronoUnit.DAYS.between(from, target.end) + 1.0) / 7
            val left = max(0.0, amount - done)
            val perWeek = left / weeks
            val live = steps.filter { !it.stopped && !it.finished }
            val repeating = live.filter { it.counts != Counts.WHEN_FINISHED && it.days.isNotEmpty() }
            val have = repeating.sumOf { it.days.size }
            val once = if (repeating.any { it.counts == Counts.LOGGED_NUMBER }) perTime else 1.0
            val need = if (once != null && once > 0) ceil(perWeek / once - 1e-9).toInt().coerceIn(1, 7 * max(1, repeating.size)) else have
            val want = when {
                have == 0 || amount == target.amount -> have
                need > have -> need
                amount < target.amount -> max(need, floor(have * amount / target.amount + .5).toInt()).coerceAtMost(have)
                else -> have
            }
            val changed = if (want == have) emptyMap() else Replan.times(repeating, want, rest).associateBy { it.id }
            val next = steps.map { changed[it.id] ?: it }
            val sessions = next.filter { it.id in repeating.map(Step::id) }.sumOf { it.days.size } * weeks
            return Ask(
                target = if (amount == target.amount) target else target.copy(amount = amount, title = if (target.title == Say.amount(target.amount, target.unit)) Say.amount(amount, target.unit) else target.title),
                steps = next, perWeek = perWeek,
                minutes = next.filter { !it.stopped && !it.finished }.sumOf { it.days.size * it.minutes },
                each = if (repeating.any { it.counts == Counts.LOGGED_NUMBER } && sessions > 0) left / sessions else null,
            )
        }

        /** The numbers a slider offers around [amount]: round steps, up to twice as much. The amount itself is always one of them. */
        fun scale(amount: Double): List<Double> {
            val by = generateSequence(1.0) { it * 10 }.flatMap { listOf(it, 2 * it, 5 * it) }.first { it * 24 >= amount }
            val top = max(ceil(amount * 2 / by), 5.0).toInt()
            return ((1..top).map { it * by } + amount).distinct().sorted()
        }
    }
}
