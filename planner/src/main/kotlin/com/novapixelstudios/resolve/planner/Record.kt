package com.novapixelstudios.resolve.planner

import java.time.LocalDate

/** What the record page says. A bad day ends a run, but it never takes the days before it away. */
data class Runs(val now: Int, val best: Int)

/** Planned time against real time for one kind of work. */
data class Honest(val title: String, val planned: Int, val real: Int, val times: Int, val stepId: Long? = null) {
    val off: Int get() = real - planned
}

object Record {
    fun mark(date: LocalDate, today: LocalDate, day: Day?, items: List<Item>, rest: Boolean): DayMark {
        val open = items.count { !it.state.answered }
        val end = when {
            date > today -> DayEnd.AHEAD
            day?.closed == true && open == 0 -> DayEnd.RESOLVED
            date == today -> if (rest) DayEnd.REST else DayEnd.TODAY
            open > 0 -> DayEnd.LEFT_OPEN
            day?.signed == true -> DayEnd.RESOLVED
            rest -> DayEnd.REST
            else -> DayEnd.NOT_SIGNED
        }
        return DayMark(date, end, open)
    }

    /** Resolved days in a row, up to today. Rest days that were planned keep a run going. */
    fun runs(marks: List<DayMark>): Runs {
        var run = 0
        var best = 0
        for (mark in marks.sortedBy { it.date }) when (mark.end) {
            DayEnd.RESOLVED, DayEnd.REST -> best = maxOf(best, ++run)
            DayEnd.LEFT_OPEN, DayEnd.NOT_SIGNED -> run = 0
            DayEnd.TODAY, DayEnd.AHEAD -> Unit
        }
        return Runs(run, best)
    }

    /** How much of what was signed got done, from 0 to 100. */
    fun score(items: List<Item>): Int? {
        val answered = items.filter { it.state.answered }
        return if (answered.isEmpty()) null else answered.count { it.state == State.DONE } * 100 / answered.size
    }

    /** Why things move, most common first. */
    fun reasons(items: List<Item>): List<Pair<Reason, Int>> =
        items.filter { it.state == State.MOVED || it.state == State.DROPPED }.mapNotNull { it.reason }
            .groupingBy { it }.eachCount().toList().sortedWith(compareBy({ -it.second }, { it.first }))

    /** Averages per step, or per title for one-off things. Only work that was timed counts. */
    fun honest(items: List<Item>, atLeast: Int = 2): List<Honest> =
        items.filter { it.state == State.DONE && it.tookMinutes != null }
            .groupBy { it.stepId?.toString() ?: it.title.lowercase().trim() }.values
            .filter { it.size >= atLeast }
            .map { same ->
                Honest(
                    title = same.maxBy { it.day }.title,
                    planned = same.map { it.minutes }.average().toInt(),
                    real = same.map { it.tookMinutes!! }.average().toInt(),
                    times = same.size,
                    stepId = same.first().stepId,
                )
            }
            .sortedByDescending { kotlin.math.abs(it.off) }

    /** A plan length that matches real days: the average, rounded up to five minutes. */
    fun fitting(honest: Honest): Int = (honest.real + 4) / 5 * 5
}
