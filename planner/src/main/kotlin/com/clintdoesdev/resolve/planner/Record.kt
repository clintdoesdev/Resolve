package com.clintdoesdev.resolve.planner

import java.time.LocalDate

/** Planned time against real time for one kind of work. */
data class Honest(val title: String, val planned: Int, val real: Int, val times: Int, val stepId: Long? = null) {
    val off: Int get() = real - planned
}

object Record {
    fun mark(date: LocalDate, today: LocalDate, day: Day?, items: List<Item>, rest: Boolean): DayMark = mark(date, today, day, items.count { !it.state.answered }, rest)

    fun mark(date: LocalDate, today: LocalDate, day: Day?, open: Int, rest: Boolean): DayMark {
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
        items.filter { it.state == State.DONE && it.tookMinutes != null && it.minutes > 0 }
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
