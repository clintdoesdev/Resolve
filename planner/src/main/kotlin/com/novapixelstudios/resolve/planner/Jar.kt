package com.novapixelstudios.resolve.planner

import java.time.LocalDate

/** Money that a missed must costs. The app only counts: it is paid by hand. */
data class Jar(val on: Boolean = false, val each: Int = 1000, val currency: String = "₦", val to: String = "", /** Counted from this day on. It moves along when the jar is emptied. */ val since: LocalDate? = null) {
    fun say(count: Int): String = currency + Say.number(count.toDouble() * each)

    companion object {
        /** Musts that were moved or dropped. A rough day, and what was not needed after all, cost nothing. */
        fun missed(items: List<Item>, since: LocalDate): List<Item> =
            items.filter { it.day >= since && it.must && (it.state == State.MOVED || it.state == State.DROPPED) && it.reason != Reason.ROUGH_DAY && it.reason != Reason.NOT_NEEDED }
    }
}
