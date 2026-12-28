package com.novapixelstudios.resolve.planner

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** What came of one day, in numbers. */
data class DayWork(val date: LocalDate, val items: Int, val open: Int, val done: Int, val minutes: Int, val musts: Int, val kept: Int) {
    /** 0 for nothing, then four steps up to 1: how bright the light of a day is. */
    val light: Float get() = when (done) { 0 -> 0f; in 1..2 -> .22f; in 3..4 -> .45f; in 5..6 -> .72f; else -> 1f }
}

/** The numbers of a few days together. */
data class Total(val days: Int, val active: Int, val done: Int, val minutes: Int, val musts: Int, val kept: Int) {
    val keptPart: Int? get() = if (musts == 0) null else (kept * 100 + musts / 2) / musts
}

/**
 * How every day went since the first one that was signed. It is loaded once and shared, because the record, the chain, the
 * year and the widgets all read from it.
 */
class History(val today: LocalDate, val first: LocalDate?, days: List<Day>, work: List<DayWork>, private val hours: Hours) {
    private val dayOf = days.associateBy { it.date }
    private val workOf = work.associateBy { it.date }

    /** Days before the app was first used are nobody's fault, so they are not in here. */
    val marks: List<DayMark> = generateSequence(first ?: today) { it.plusDays(1) }.takeWhile { it <= today }.map { mark(it) }.toList()
    val ends: Map<LocalDate, DayEnd> = marks.associate { it.date to it.end }
    val chain: Chain = Chain.of(marks) { date -> workOf[date]?.let { it.kept >= it.musts } ?: true }

    private fun mark(date: LocalDate): DayMark = Record.mark(date, today, dayOf[date], workOf[date]?.open ?: 0, hours.restsOn(date, dayOf[date]))

    fun work(date: LocalDate): DayWork? = workOf[date]

    /** The days from [from] to [to] that are over or on now, since the first one. */
    private fun seen(from: LocalDate, to: LocalDate): List<LocalDate> =
        generateSequence(maxOf(from, first ?: today)) { it.plusDays(1) }.takeWhile { it <= minOf(to, today) }.toList()

    fun total(from: LocalDate, to: LocalDate): Total {
        val days = seen(from, to)
        val work = days.mapNotNull(workOf::get)
        return Total(days.size, work.count { it.done > 0 }, work.sumOf { it.done }, work.sumOf { it.minutes }, work.sumOf { it.musts }, work.sumOf { it.kept })
    }

    companion object {
        fun empty(today: LocalDate) = History(today, null, emptyList(), emptyList(), Hours())
    }
}

/** How long one goal has been kept up: in days for something daily, in weeks for the rest. */
data class GoalRun(val count: Int, val daily: Boolean, val perWeek: Int, /** The last ones, oldest first. The last of them is still open when it is null. */ val last: List<Boolean?>)

object GoalRuns {
    private const val SHOWN = 6

    /** [done] are the days on which one of the [steps] was done, one for each time. */
    fun of(steps: List<Step>, done: List<LocalDate>, today: LocalDate, rest: Set<DayOfWeek> = emptySet()): GoalRun? {
        val live = steps.filter { !it.stopped && !it.finished }
        if (live.isEmpty() || done.isEmpty()) return null
        val perWeek = live.sumOf { it.days.size }
        val daily = live.any { step -> DayOfWeek.entries.all { it in step.days || it in rest } }
        return if (daily) days(done.toSet(), today, rest, perWeek) else weeks(done, today, perWeek.coerceAtLeast(1), live.none { it.days.isNotEmpty() })
    }

    private fun days(done: Set<LocalDate>, today: LocalDate, rest: Set<DayOfWeek>, perWeek: Int): GoalRun {
        val first = done.min()
        val back = generateSequence(today) { it.minusDays(1) }.takeWhile { it >= first }.filter { it.dayOfWeek !in rest || it in done }.toList()
        val now = today in done
        val count = back.dropWhile { it == today && !now }.takeWhile { it in done }.size
        return GoalRun(count, true, perWeek, back.take(SHOWN).map { if (it == today && !now) null else it in done }.reversed())
    }

    private fun weeks(done: List<LocalDate>, today: LocalDate, perWeek: Int, loose: Boolean): GoalRun {
        val need = if (loose) 1 else perWeek
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val inWeek = done.groupingBy { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }.eachCount()
        val back = generateSequence(monday) { it.minusWeeks(1) }.takeWhile { it >= inWeek.keys.min() }.toList()
        fun full(week: LocalDate) = (inWeek[week] ?: 0) >= need
        // The first week often starts in the middle, so anything done in it is enough.
        fun ok(week: LocalDate) = full(week) || (week == back.last() && week != monday && (inWeek[week] ?: 0) > 0)
        val now = full(monday)
        val count = back.dropWhile { it == monday && !now }.takeWhile(::ok).size
        return GoalRun(count, false, need, back.take(SHOWN).map { if (it == monday && !now) null else ok(it) }.reversed())
    }
}
