package com.clintdoesdev.resolve.planner

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Thrown when something would break one of the rules the app is built on. */
class RuleBroken(message: String) : IllegalStateException(message)

/** What still stands between a list and a signature. */
sealed interface Problem {
    data object NothingPlanned : Problem
    data object TooManyMusts : Problem
    data class MustNeedsTime(val item: Item) : Problem

    /** More is planned than there is time for. This one can be accepted, the others can not. */
    data class TooMuch(val minutes: Int) : Problem
}

/** The old item, now closed, and the copy that carries it on. */
data class Move(val old: Item, val copy: Item)

/**
 * Every change an item or a day can go through.
 *
 * 1. An item is always in exactly one state.
 * 2. Nothing can be deleted from a signed day.
 * 3. A day closes only when nothing on it is open.
 * 4. Moving an item makes a new one on the new day and adds one to its move count.
 */
object Rules {
    const val MUSTS = 3
    const val LATERS = 2
    const val LATER_MINUTES = 10L
    const val MOVES = 3
    const val YEAR_GOALS = 5
    const val ACTIVE_TARGETS = 3

    private fun need(ok: Boolean, message: () -> String) {
        if (!ok) throw RuleBroken(message())
    }

    private fun needOpen(item: Item) = need(!item.state.answered) { "\"${item.title}\" already has an answer" }

    /** Only musts can ring until they are answered. Anything else that asks for it gets three calls. */
    fun levelOf(item: Item): Level = if (item.level == Level.RELENTLESS && !item.must) Level.FIRM else item.level

    // ---- one item

    fun start(item: Item, now: Long): Item {
        needOpen(item)
        need(item.state == State.OPEN) { "\"${item.title}\" is already running" }
        return item.copy(state = State.RUNNING, startedAt = now, pausedAt = null, pausedMs = 0, addedMinutes = 0, callAt = null)
    }

    /**
     * Changes the plan of an open item, and keeps what happened in step with it. Something that runs and gets a later time
     * waits for that time again. With an earlier time, the timer counts from there. A new length is the whole length, so
     * minutes that were added before are part of it.
     */
    fun edit(old: Item, new: Item, now: LocalDateTime, msAt: (LocalDateTime) -> Long): Item {
        needOpen(old)
        val again = new.start != old.start || new.day != old.day
        // The page can have been open for a while. What happened since then is in [old].
        val item = new.copy(
            state = old.state, startedAt = old.startedAt, pausedAt = old.pausedAt, pausedMs = old.pausedMs,
            addedMinutes = if (new.minutes == old.minutes) old.addedMinutes else 0,
            laters = if (again) 0 else old.laters, callAt = if (again) null else old.callAt,
        )
        if (old.state != State.RUNNING || !again) return item
        val at = item.start?.let(item.day::atTime)
        return when {
            item.ahead(now) -> notBegun(item)
            at != null && item.day == now.toLocalDate() -> msAt(at).let { item.copy(startedAt = it, pausedMs = 0, pausedAt = old.pausedAt?.coerceAtLeast(it)) }
            else -> item
        }
    }

    private fun notBegun(item: Item) = item.copy(state = State.OPEN, startedAt = null, pausedAt = null, pausedMs = 0, addedMinutes = 0, parts = Routine.fresh(item.parts))

    /** Takes back a start that came before its time. It calls again when it is due. */
    fun wait(item: Item, now: LocalDateTime): Item {
        need(item.state == State.RUNNING && item.ahead(now)) { "\"${item.title}\" has no time to wait for" }
        return notBegun(item)
    }

    fun pause(item: Item, now: Long): Item {
        need(item.state == State.RUNNING) { "Only a running item can be paused" }
        return if (item.paused) item else item.copy(pausedAt = now)
    }

    fun resume(item: Item, now: Long): Item {
        need(item.state == State.RUNNING) { "Only a running item can go on" }
        val since = item.pausedAt ?: return item
        return item.copy(pausedAt = null, pausedMs = item.pausedMs + (now - since))
    }

    fun extend(item: Item, minutes: Int): Item {
        need(item.state == State.RUNNING && !item.endless) { "Only a running item with a length can get more time" }
        return item.copy(addedMinutes = item.addedMinutes + minutes)
    }

    /** On to the next part of a routine, before the time of this one is over. */
    fun nextPart(item: Item, now: Long): Item {
        need(item.state == State.RUNNING) { "Only a running item can go on" }
        return item.copy(parts = Routine.skip(item.parts, item.workedMs(now)))
    }

    fun canPutOff(item: Item): Boolean = item.state == State.OPEN && item.laters < LATERS

    /** "10 min": the calls stop and start again in ten minutes. It works twice. */
    fun putOff(item: Item, now: LocalDateTime): Item {
        needOpen(item)
        need(canPutOff(item)) { "\"${item.title}\" was put off twice already" }
        return item.copy(laters = item.laters + 1, callAt = now.plusMinutes(LATER_MINUTES).withSecond(0).withNano(0))
    }

    fun done(item: Item, now: Long): Item {
        needOpen(item)
        val took = item.startedAt?.let { ((item.workedMs(now) + Item.MINUTE / 2) / Item.MINUTE).toInt().coerceAtLeast(1) }
        return item.copy(state = State.DONE, answeredAt = now, tookMinutes = took, pausedAt = null, callAt = null)
    }

    fun drop(item: Item, reason: Reason, now: Long): Item {
        needOpen(item)
        return item.copy(state = State.DROPPED, reason = reason, answeredAt = now, pausedAt = null, callAt = null)
    }

    /** After three moves an item has to get smaller or go. */
    fun mustShrink(item: Item): Boolean = item.moves >= MOVES

    /**
     * Moves an item to a later day. [minutes] can make it smaller on the way, which starts its move count again:
     * a smaller promise is a new one.
     */
    fun move(item: Item, to: LocalDate, reason: Reason, now: Long, start: LocalTime? = item.start, minutes: Int = item.minutes): Move {
        needOpen(item)
        need(to > item.day) { "An item can only move forward" }
        // Something without a length gets smaller by getting one.
        val smaller = minutes < item.minutes || item.minutes == 0 && minutes > 0
        need(!mustShrink(item) || smaller) { "\"${item.title}\" was moved three times. Shrink it or drop it" }
        val copy = Item(
            day = to,
            title = item.title,
            start = start,
            minutes = minutes,
            must = false,
            level = item.level,
            moves = if (smaller) 0 else item.moves + 1,
            stepId = item.stepId,
            movedFrom = item.id,
            stop = item.stop,
            parts = Routine.fresh(item.parts).let { if (smaller) Routine.fit(it, minutes) else it },
            bigDay = item.bigDay,
        )
        return Move(item.copy(state = State.MOVED, reason = reason, answeredAt = now, pausedAt = null, callAt = null), copy)
    }

    /** Takes back a wrong tap. A moved item is taken back by removing its copy as well. */
    fun undo(item: Item): Item {
        need(item.state.answered) { "\"${item.title}\" has no answer to take back" }
        val running = item.startedAt != null
        return item.copy(
            state = if (running) State.RUNNING else State.OPEN,
            pausedAt = if (running) item.answeredAt else null,
            answeredAt = null, tookMinutes = null, reason = null, movedTo = null, parts = if (running) item.parts else Routine.fresh(item.parts),
        )
    }

    // ---- one day

    fun problems(items: List<Item>, freeMinutes: Int): List<Problem> = buildList {
        if (items.isEmpty()) add(Problem.NothingPlanned)
        if (items.count { it.must } > MUSTS) add(Problem.TooManyMusts)
        items.filter { it.must && it.start == null }.forEach { add(Problem.MustNeedsTime(it)) }
        val over = items.sumOf { it.minutes } - freeMinutes
        if (over > 0) add(Problem.TooMuch(over))
    }

    fun sign(day: Day, items: List<Item>, now: Long, acceptTooMuch: Boolean = false): Day {
        need(!day.signed) { "This day is already signed" }
        val stop = problems(items, day.freeMinutes).filter { it !is Problem.TooMuch || !acceptTooMuch }
        need(stop.isEmpty()) { "Not ready to sign: $stop" }
        return day.copy(signedAt = now)
    }

    fun canRemove(day: Day?): Boolean = day == null || !day.signed

    fun checkRemove(day: Day?, item: Item) =
        need(canRemove(day)) { "\"${item.title}\" is on a signed day. Move it or drop it" }

    fun canClose(items: List<Item>): Boolean = items.all { it.state.answered }

    fun close(day: Day, items: List<Item>, now: Long): Day {
        need(day.signed) { "A day is signed before it is closed" }
        need(canClose(items)) { "${items.count { !it.state.answered }} still need an answer" }
        return day.copy(closedAt = now)
    }

    /** Rest is planned: a day can only become a rest day before it starts. */
    fun canRest(date: LocalDate, today: LocalDate): Boolean = date > today

    // ---- a rough day

    /** The order things are kept in when a day has to get smaller: what is running, then musts, then the rest by time. */
    fun keepOrder(items: List<Item>): List<Item> = items.filter { !it.state.answered }.sortedWith(
        compareBy<Item> { it.state != State.RUNNING }.thenBy { !it.must }.thenBy { it.start ?: LocalTime.MAX }.thenBy { it.id },
    )
}
