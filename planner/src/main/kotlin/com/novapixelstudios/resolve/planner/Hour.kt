package com.novapixelstudios.resolve.planner

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** One hour of the day: how much was planned or started in it, and how much of that got done. */
data class Hour(val hour: Int, val all: Int, val done: Int) {
    /** Nothing is said about an hour with less than three things in it. */
    val part: Float? get() = if (all < BestHours.ENOUGH) null else done.toFloat() / all
}

/** An open item that sits in a weak hour, and the time that suits it better. */
data class Better(val item: Item, val at: LocalTime, val now: Hour, val then: Hour)

/** When things really get done, read from what happened and not from what was planned. */
object BestHours {
    const val ENOUGH = 3

    /** How much better an hour has to be before a move is worth talking about. */
    private const val CLEARLY = .25f

    /** All 24 hours. A thing counts in the hour it was started, or planned when it never was. */
    fun of(items: List<Item>, localAt: (Long) -> LocalDateTime): List<Hour> {
        val all = IntArray(24)
        val done = IntArray(24)
        for (item in items) {
            if (!item.state.answered) continue
            val hour = item.startedAt?.let { localAt(it).hour } ?: item.start?.hour
                ?: item.answeredAt?.takeIf { item.state == State.DONE }?.let { localAt(it).hour } ?: continue
            all[hour]++
            if (item.state == State.DONE) done[hour]++
        }
        return List(24) { Hour(it, all[it], done[it]) }
    }

    /** The two hours in a row in which most gets done, or the one hour when no two are next to each other. Null when there is not enough to go by. */
    fun window(hours: List<Hour>): IntRange? {
        val known = hours.filter { it.part != null }
        if (known.size < 3) return null
        val top = known.maxOf { it.all }
        // The share counts first. Between two that are close, the hour that is used more wins.
        fun worth(h: Hour) = (h.part ?: 0f) + .15f * h.all / top
        val best = (0..22).filter { hours[it].part != null && hours[it + 1].part != null }.maxByOrNull { worth(hours[it]) + worth(hours[it + 1]) }
        val alone = known.maxBy(::worth)
        // A day of fixed times has gaps in it. A single hour that is clearly better counts as well.
        if (best == null || worth(alone) > (worth(hours[best]) + worth(hours[best + 1])) / 2 + CLEARLY) return alone.hour..alone.hour
        return best..best + 1
    }

    /** The first open thing that would do better at another time on the same day. */
    fun better(items: List<Item>, hours: List<Hour>, now: LocalDateTime, day: Hours): Better? {
        val window = window(hours) ?: return null
        val top = window.map { hours[it] }.maxBy { it.part ?: 0f }
        val at = LocalTime.of(top.hour, 0)
        fun free(date: LocalDate, item: Item): Boolean {
            val from = at.toSecondOfDay() / 60
            return items.none { other ->
                val start = other.start?.let { it.toSecondOfDay() / 60 }
                other.id != item.id && other.day == date && start != null && start < from + item.minutes && from < start + other.minutes
            }
        }
        return items.filter { it.state == State.OPEN && it.start != null && it.day.atTime(at) > now && it.day != SOMEDAY }
            .sortedWith(compareBy<Item> { it.day }.thenBy { !it.must })
            .firstNotNullOfOrNull { item ->
                val here = hours[item.start!!.hour]
                val part = here.part ?: return@firstNotNullOfOrNull null
                if (item.start.hour in window || top.part!! - part < CLEARLY || !free(item.day, item) || !day.awakeAt(at)) null else Better(item, at, here, top)
            }
    }
}
