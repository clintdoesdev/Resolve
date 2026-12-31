package com.novapixelstudios.resolve.planner

import java.time.LocalDate
import java.time.LocalDateTime

/** A ring that is due, with the item it is about. */
data class Due(val ring: Ring, val item: Item?)

/**
 * Everything the alarms need to know, and nothing else.
 *
 * It is small enough to keep in storage that opens before the first unlock, so a phone that restarts at night can
 * still ring in the morning.
 */
data class Plan(
    val hours: Hours = Hours(),
    val wakeAlarm: Boolean = false,
    /** The last day whose wake-up alarm was answered. */
    val up: LocalDate? = null,
    /** Mornings and closing times only ring once the app is set up. */
    val welcomed: Boolean = true,
    val days: List<Day> = emptyList(),
    /** Open and running items. */
    val items: List<Item> = emptyList(),
    val lastRings: Map<Long, LocalDateTime> = emptyMap(),
    /** Test alarms that were asked for. */
    val tests: List<LocalDateTime> = emptyList(),
    /** Days in a row that end tonight if today is not closed. 0 when there is nothing to lose. */
    val atRisk: Int = 0,
    /** The last seven days of the chain, up to today. Null is a day before the first one. */
    val week: List<LinkKind?> = emptyList(),
) {
    /** Whether [date] needs no wake-up alarm any more: it was answered, or the day was signed after the time it is set for. */
    fun isUp(date: LocalDate, localAt: (Long) -> LocalDateTime): Boolean =
        up == date || days.any { day -> day.date == date && day.signedAt?.let { localAt(it) >= date.atTime(hours.wake) } == true }

    /** What rings next for each item, and for the day itself. Worked out from scratch every time. */
    fun next(now: LocalDateTime, localAt: (Long) -> LocalDateTime, nowMs: Long? = null): List<Due> {
        val ladder = Ladder(hours, wakeAlarm)
        val dayOf = days.associateBy { it.date }
        val today = now.toLocalDate()
        return buildList {
            for (item in items) {
                val day = dayOf[item.day]
                val ring = when (item.state) {
                    State.RUNNING -> item.endsAt?.let { ladder.timeUp(item, localAt(it), now, day) }
                    else -> ladder.next(item, now, lastRings[item.id], day, day?.signedAt?.let(localAt))
                }
                if (ring != null) add(Due(ring, item))
                if (nowMs != null) ladder.nextPart(item, nowMs, localAt, day)?.let { add(Due(it, item)) }
            }
            for (date in listOf(today.minusDays(1), today)) {
                val day = dayOf[date] ?: continue
                ladder.closeDay(day, items.filter { it.day == date }, now)?.let { add(Due(it, null)) }
            }
            if (welcomed) ladder.save(dayOf[today] ?: Day(today), items.filter { it.day == today }, now, atRisk)?.let { add(Due(it, null)) }
            if (welcomed) {
                ladder.morning(now, { dayOf[it]?.signed == true }, { hours.restsOn(it, dayOf[it]) }, { isUp(it, localAt) })?.let { add(Due(it, null)) }
            }
            tests.filter { it > now }.minOrNull()?.let { add(Due(Ring(null, Stage.TEST, it, loud = false), null)) }
        }
    }
}
