package com.novapixelstudios.resolve.planner

import java.time.LocalDate

/** What one day is in the chain. */
enum class LinkKind {
    /** Closed with nothing left open. */
    DONE,

    /** A rest day that was planned. */
    REST,

    /** Missed, and a spare link took its place. */
    SPARE,

    /** Missed, and made up for by the two days after it. */
    MENDED,

    /** Missed, and the chain ended here. */
    MISSED,
    TODAY,
}

/** One day, and how many days in a row there were at the end of it. */
data class Link(val date: LocalDate, val kind: LinkKind, val run: Int)

/** A part of the chain without a gap. */
data class Stretch(val from: LocalDate, val to: LocalDate, val run: Int, val spares: Int)

/**
 * Days in a row, as a chain.
 *
 * One bad day does not take a chain away. Every seven days earn a spare link, two can wait, and a missed day uses one up by
 * itself. Without a spare the chain ends, but it is mended when every must is kept on the next two days. Nothing of this is
 * stored: it is worked out from the days, so the same days always give the same chain.
 */
data class Chain(val links: List<Link>, val now: Int, val best: Int, val spares: Int) {
    /** Days until the next spare link, or null when two are waiting. */
    val nextSpare: Int? get() = if (spares >= SPARES) null else EARN - now % EARN

    fun on(date: LocalDate): Link? = links.firstOrNull { it.date == date }

    /** What the run was on the last day that ended it, for as long as two good days can still bring it back. */
    val mendable: Int? get() {
        val at = links.indexOfLast { it.kind == LinkKind.MISSED }
        if (at < 1 || links[at - 1].kind == LinkKind.MISSED) return null
        return links[at - 1].run.takeIf { it > 1 && links.drop(at + 1).count { link -> link.kind == LinkKind.DONE } < 2 }
    }

    /** The longest stretch between two days, for a look back at a year. */
    fun longest(from: LocalDate, to: LocalDate): Stretch? {
        var best: Stretch? = null
        var open = emptyList<Link>()
        for (link in links.filter { it.date in from..to }) {
            open = if (link.kind == LinkKind.MISSED) emptyList() else if (link.kind == LinkKind.TODAY) open else open + link
            val run = open.count { it.kind == LinkKind.DONE || it.kind == LinkKind.REST }
            if (run > (best?.run ?: 0)) best = Stretch(open.first().date, link.date, run, open.count { it.kind == LinkKind.SPARE })
        }
        return best
    }

    companion object {
        /** Days in a row that earn a spare link, and how many can wait. */
        const val EARN = 7
        const val SPARES = 2

        /** Days in a row that are worth a picture. */
        val MILESTONES = listOf(7, 14, 30, 50, 100, 200, 365)

        /** [kept] says whether every must of a day got done. It only matters for mending. */
        fun of(marks: List<DayMark>, kept: (LocalDate) -> Boolean = { true }): Chain {
            val links = ArrayList<Link>()
            var run = 0
            var best = 0
            var spares = 0
            // The last day that broke the chain: where it is, how long the chain was, and how much of the mending is done.
            var gap = -1
            var lost = 0
            var mended = 0

            fun add(date: LocalDate, kind: LinkKind) { links += Link(date, kind, run) }
            for (mark in marks.sortedBy { it.date }) when (mark.end) {
                DayEnd.AHEAD -> Unit
                DayEnd.TODAY -> add(mark.date, LinkKind.TODAY)
                DayEnd.RESOLVED, DayEnd.REST -> {
                    var before = run++
                    val rest = mark.end == DayEnd.REST
                    if (gap >= 0 && !rest) {
                        if (kept(mark.date)) mended++ else gap = -1
                    }
                    add(mark.date, if (rest) LinkKind.REST else LinkKind.DONE)
                    if (gap >= 0 && mended == 2) {
                        links[gap] = links[gap].copy(kind = LinkKind.MENDED, run = lost)
                        for (i in gap + 1..links.lastIndex) links[i] = links[i].copy(run = links[i].run + lost)
                        run += lost
                        before = lost
                        gap = -1
                    }
                    if (run / EARN > before / EARN && spares < SPARES) spares++
                    best = maxOf(best, run)
                }
                DayEnd.LEFT_OPEN, DayEnd.NOT_SIGNED -> if (spares > 0 && run > 0) {
                    spares--
                    add(mark.date, LinkKind.SPARE)
                } else {
                    // A second miss in a row is not mended: only the last chain can be.
                    gap = if (run > 0) links.size else -1
                    lost = run
                    mended = 0
                    run = 0
                    add(mark.date, LinkKind.MISSED)
                }
            }
            return Chain(links, run, best, spares)
        }
    }
}
