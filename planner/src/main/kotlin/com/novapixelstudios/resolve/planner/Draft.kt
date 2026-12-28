package com.novapixelstudios.resolve.planner

import java.time.LocalDate
import java.time.LocalTime

/** Why something is on the draft of a day. The order here is the order the day fills up in. */
enum class Why { MOVED_HERE, ALREADY_PLANNED, FIXED_TIME, DUE, BEHIND, NO_DATE }

/** Something that could be done on the day, and whether the draft has room for it. */
data class Candidate(val item: Item, val why: Why, val picked: Boolean)

/**
 * Drafts a day from the goals, in a fixed order: what was moved here, what has a set time, what is due, then what is
 * behind. It stops when the hours run out. These are plain rules, so the same plan always gives the same day.
 */
object Drafter {
    fun draft(
        date: LocalDate,
        freeMinutes: Int,
        /** What is on the day already. */
        planned: List<Item>,
        steps: List<Step>,
        paceOf: (Long) -> Pace?,
        /** Things without a date. They are offered, never picked. */
        someday: List<Item> = emptyList(),
        rest: Boolean = false,
    ): List<Candidate> {
        val taken = planned.mapNotNull { it.stepId }.toSet()
        val free = steps.filter { it.id !in taken && !it.stopped && !it.finished && it.from <= date }
        val scheduled = if (rest) emptyList() else free.filter { it.runsOn(date) }
        val behind = if (rest) {
            emptyList()
        } else {
            free.filter { it !in scheduled && it.targetId != null && paceOf(it.targetId)?.state == PaceState.SLIPPING }
        }
        val order = buildList {
            planned.filter { it.movedFrom != null }.sortedWith(byTime).forEach { add(it to Why.MOVED_HERE) }
            planned.filter { it.movedFrom == null }.sortedWith(byTime).forEach { add(it to Why.ALREADY_PLANNED) }
            scheduled.filter { it.start != null }.sortedBy { it.start }.forEach { add(it.on(date) to Why.FIXED_TIME) }
            scheduled.filter { it.start == null }.sortedWith(compareBy<Step> { it.due != date }.thenByDescending { it.must }.thenBy { it.id })
                .forEach { add(it.on(date) to Why.DUE) }
            behind.sortedByDescending { step -> paceOf(step.targetId!!)!!.let { it.behind / it.amount } }.forEach { add(it.on(date) to Why.BEHIND) }
            someday.sortedByDescending { it.moves }.forEach { add(it.copy(day = date) to Why.NO_DATE) }
        }
        var left = freeMinutes
        var musts = 0
        return order.map { (item, why) ->
            // What the user put on the day stays on it. The draft only decides about what it adds.
            val fits = when (why) {
                Why.MOVED_HERE, Why.ALREADY_PLANNED -> true
                Why.NO_DATE -> false
                else -> item.minutes <= left
            }
            if (fits) left -= item.minutes
            val must = fits && item.must && item.start != null && musts < Rules.MUSTS
            if (must) musts++
            Candidate(item.copy(must = must), why, fits)
        }
    }

    private val byTime = compareBy<Item> { it.start ?: LocalTime.MAX }.thenBy { it.id }

    /** One day's worth of a step. */
    fun Step.on(date: LocalDate) =
        Item(day = date, title = title, start = start, minutes = minutes, must = must, level = level, stepId = id, stop = stop, parts = parts)
}
