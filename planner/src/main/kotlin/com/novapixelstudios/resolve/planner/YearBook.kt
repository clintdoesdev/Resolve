package com.novapixelstudios.resolve.planner

import java.time.LocalDate
import java.time.Month

/** What is kept about a year itself: a letter to its last day, and when it was signed. */
data class YearNote(val year: Int, val letter: String = "", val sealedAt: Long? = null, val signedAt: Long? = null) {
    val sealed: Boolean get() = sealedAt != null
    val signed: Boolean get() = signedAt != null
    val opensOn: LocalDate get() = LocalDate.of(year, 12, 31)

    /** A sealed letter opens on the last day of its year, and not before. */
    fun opensToday(today: LocalDate): Boolean = sealed && today >= opensOn
}

/** The thing that was moved most before it got done. */
data class Stubborn(val title: String, val moves: Int, val took: Int?, val first: LocalDate, val done: LocalDate)

/** How far one goal of a year came. */
data class Landing(val title: String, val part: Float) {
    val landed: Boolean get() = part >= .999f
}

/** What one year came to. A part is null, or empty, when the year has too little in it to say something about it. */
data class YearBook(
    val year: Int,
    val closed: Int,
    /** Days since the app was first used, and how many of them were for rest. */
    val outOf: Int, val rested: Int,
    val longest: Stretch?,
    val total: Total,
    val brightest: Month?,
    val best: IntRange?, val hours: List<Hour>,
    val stubborn: Stubborn?,
    val goals: List<Landing>,
) {
    companion object {
        fun of(year: Int, history: History, items: List<Item>, goals: List<Landing>, hours: List<Hour>): YearBook {
            val from = LocalDate.of(year, 1, 1)
            val to = LocalDate.of(year, 12, 31)
            val marks = history.marks.filter { it.date in from..to }
            val months = Month.entries.map { m -> m to history.total(LocalDate.of(year, m, 1), LocalDate.of(year, m, 1).plusMonths(1).minusDays(1)).minutes }.filter { it.second > 0 }
            return YearBook(
                year = year,
                closed = marks.count { it.end == DayEnd.RESOLVED }, outOf = marks.size, rested = marks.count { it.end == DayEnd.REST },
                longest = history.chain.longest(from, to)?.takeIf { it.run > 1 },
                total = history.total(from, to),
                brightest = if (months.size < 3) null else months.maxBy { it.second }.first,
                best = BestHours.window(hours), hours = hours,
                stubborn = stubborn(items),
                goals = goals,
            )
        }

        private fun stubborn(items: List<Item>): Stubborn? {
            val byId = items.associateBy { it.id }
            val last = items.filter { it.state == State.DONE && it.moves >= 2 && it.answeredAt != null }.maxByOrNull { it.moves } ?: return null
            var first = last
            while (true) first = first.movedFrom?.let(byId::get) ?: break
            return Stubborn(last.title, last.moves, last.tookMinutes, first.day, last.day)
        }

        /** [parts] is how far each quarter of a goal came, from 0 up. */
        fun landing(title: String, parts: List<Float>) = Landing(title, if (parts.isEmpty()) 0f else parts.map { it.coerceIn(0f, 1f) }.average().toFloat())
    }
}
