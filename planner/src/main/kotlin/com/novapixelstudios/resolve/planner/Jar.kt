package com.novapixelstudios.resolve.planner

/** Money that a missed must costs. The app only counts: it is paid by hand. */
data class Jar(val on: Boolean = false, val each: Int = 1000, val currency: String = "₦", val to: String = "", /** Counts what was missed after this moment. It moves along when the jar is emptied. */ val since: Long? = null) {
    fun say(count: Int): String = currency + Say.number(count.toDouble() * each)

    companion object {
        /** Musts that were moved or dropped after [since]. A rough day, and what was not needed after all, cost nothing. */
        fun missed(items: List<Item>, since: Long): List<Item> = items.filter { missed(it) && (it.answeredAt ?: 0) >= since }

        fun missed(item: Item): Boolean =
            item.must && (item.state == State.MOVED || item.state == State.DROPPED) && item.reason != Reason.ROUGH_DAY && item.reason != Reason.NOT_NEEDED

        /** What one missed must can cost: ten steps that make sense for the money. */
        fun prices(currency: String): List<Int> = when (currency) {
            "₦" -> listOf(200, 500, 1000, 1500, 2000, 3000, 4000, 5000, 7500, 10_000)
            "KSh", "₹", "¥", "₽" -> listOf(50, 100, 200, 300, 500, 750, 1000, 1500, 2000, 3000)
            "₵", "R" -> listOf(5, 10, 20, 30, 50, 75, 100, 150, 200, 300)
            else -> listOf(1, 2, 3, 5, 7, 10, 15, 20, 30, 50)
        }

        val Currencies = listOf("₦", "$", "€", "£", "₵", "KSh", "R", "₹")
    }
}
