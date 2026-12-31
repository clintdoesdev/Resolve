package com.clintdoesdev.resolve.ui

import com.clintdoesdev.resolve.design.Dot
import com.clintdoesdev.resolve.planner.Item
import com.clintdoesdev.resolve.planner.Proof
import com.clintdoesdev.resolve.planner.Say
import com.clintdoesdev.resolve.planner.State
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** The second line of an open item: "Must, 45 min" or "Half marathon, 40 min". */
fun Shell.under(item: Item, must: Boolean = true): String =
    listOfNotNull(if (must && item.must) "Must" else aimOf(item)?.goal?.title, Say.length(item.minutes)).joinToString(", ")

/** The second line of an answered item: what came of it. */
fun outcome(item: Item, proof: Proof?, movedTo: LocalDate?, today: LocalDate): String = when (item.state) {
    State.DONE -> {
        val took = item.tookMinutes?.let(Say::minutes)
        val number = proof?.number?.let { n -> Say.number(n) + (proof.unit?.let { " $it" } ?: "") }
        when {
            number != null && took != null -> "$number in $took"
            number != null -> number
            took != null -> took
            else -> proof?.note?.takeIf { it.isNotBlank() } ?: "Done"
        }
    }
    State.MOVED -> if (movedTo != null) "Moved to ${Say.near(movedTo, today)}" else "Moved"
    State.DROPPED -> "Dropped" + (item.reason?.let { ", ${Say.reason(it).lowercase()}" } ?: "")
    else -> ""
}

val State.dot: Dot
    get() = when (this) {
        State.DONE -> Dot.DONE
        State.MOVED -> Dot.MOVED
        State.DROPPED -> Dot.DROPPED
        else -> Dot.OPEN
    }

fun greeting(now: LocalDateTime): String = when (now.hour) {
    in 4..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

/** Whole minutes left on a running item, the way the clock shows them. It never says 0 while there is time. */
fun minutesLeft(item: Item, ms: Long): Int = item.leftMs(ms).let { if (it <= 0) 0 else (it / 60_000).toInt().coerceAtLeast(1) }

/** Where the timer of a running item is: what is left, or how long it has been when no length was set. */
fun timerSaid(item: Item, ms: Long): String {
    val worked = Say.minutes((item.workedMs(ms) / 60_000).toInt())
    return when {
        item.endless -> if (item.paused) "Paused after $worked" else if (item.workedMs(ms) < 60_000) "Just started" else "$worked so far"
        item.paused -> "Paused, ${Say.minutes(minutesLeft(item, ms))} left"
        item.leftMs(ms) > 0 -> "${Say.minutes(minutesLeft(item, ms))} left"
        else -> "Time is up"
    }
}

/** "yesterday", "Wednesday", or "13 Jan" for what is longer ago. */
fun ago(date: LocalDate, today: LocalDate): String = when (today.toEpochDay() - date.toEpochDay()) {
    1L -> "yesterday"
    in 2..6 -> Say.weekday(date)
    else -> Say.shortDate(date)
}

/** The next open thing after [now], or the first one that is late. */
fun nextUp(items: List<Item>, now: LocalTime): Item? {
    val open = items.filter { it.state == State.OPEN }
    val timed = open.filter { it.start != null }.sortedBy { it.start }
    return timed.lastOrNull { it.start!! <= now } ?: timed.firstOrNull() ?: open.firstOrNull()
}

/** "New portfolio, case study 3 of 4": the goal line under a timer. */
fun Shell.goalLine(item: Item): String? = aimOf(item)?.let { "${it.goal.title}, ${Say.number(it.done)} of ${Say.number(it.target.amount)} ${it.target.unit}" }
