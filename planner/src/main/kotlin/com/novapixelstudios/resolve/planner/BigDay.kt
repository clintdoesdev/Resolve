package com.novapixelstudios.resolve.planner

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A date that everything leads up to, such as an exam or a race, and the work it takes to be ready. */
data class BigDay(val id: Long = 0, val title: String, val date: LocalDate, /** How many times to prepare, and for how long. */ val blocks: Int = 0, val minutes: Int = 60) {
    fun daysTo(today: LocalDate): Int = ChronoUnit.DAYS.between(today, date).toInt()

    /** What a block is called on the day it is on. */
    val prep: String get() = "Prepare: $title"
}

object Prep {
    /**
     * Days for [count] blocks between [today] and the big day. They are spread evenly, the emptiest day near each point is
     * taken, and rest days come last. The day before is kept free as long as there are other days.
     */
    fun spread(day: BigDay, count: Int, today: LocalDate, planned: (LocalDate) -> Int, rests: (LocalDate) -> Boolean): List<LocalDate> {
        val all = generateSequence(today.plusDays(1)) { it.plusDays(1) }.takeWhile { it < day.date }.toList()
        val work = all.filter { !rests(it) }.ifEmpty { all }
        val days = work.dropLast(if (work.size > count) 1 else 0)
        if (days.isEmpty() || count <= 0) return emptyList()
        val load = days.associateWithTo(LinkedHashMap(), planned)
        val used = HashSet<LocalDate>()
        return List(count) { i ->
            val aim = (i + .5) * days.size / count - .5
            val near = days.withIndex().filter { count > days.size || it.value !in used }
            val pick = near.minBy { (at, date) -> kotlin.math.abs(at - aim) * 30 * count / days.size.coerceAtLeast(1) + load.getValue(date) }.value
            used += pick
            load[pick] = load.getValue(pick) + day.minutes
            pick
        }.sorted()
    }
}
