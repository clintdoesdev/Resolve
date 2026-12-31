package com.clintdoesdev.resolve.alarm

import com.clintdoesdev.resolve.data.Now
import com.clintdoesdev.resolve.planner.Item
import com.clintdoesdev.resolve.planner.Ladder
import com.clintdoesdev.resolve.planner.Level
import com.clintdoesdev.resolve.planner.Ring
import com.clintdoesdev.resolve.planner.Rules
import com.clintdoesdev.resolve.planner.Say as Words
import com.clintdoesdev.resolve.planner.Stage

/** What alerts say. State the fact, then offer the choice: no cheering and no guilt. */
class Say(private val now: Now) {
    fun line(ring: Ring, item: Item): String {
        val length = Words.length(item.minutes)
        val due = item.start?.let(Words::time)
        val late = Ladder.lateBy(item, now.local())
        return when (ring.stage) {
            Stage.HEADS_UP -> if (due == null) length ?: "Soon" else "At $due" + (length?.let { ", for $it" } ?: "")
            Stage.CALL -> if (late >= 2) listOfNotNull(late(late), length).joinToString(", ") else if (length != null) "$length, starts now" else "Starts now"
            Stage.CALL_AGAIN, Stage.THIRD_CALL -> late(late)
            Stage.FULL_ALARM -> "${late(late)}. Due ${due ?: "now"}"
            Stage.REMINDER -> "Still open. Due ${due ?: "today"}"
            Stage.NEXT_PART -> item.spot(now.ms())?.let { "${item.parts[it.index].title}, ${Words.minutes(item.parts[it.index].minutes)}" } ?: length.orEmpty()
            Stage.TIME_UP -> if (length != null) "The planned $length are over" else "The planned time is over"
            else -> length.orEmpty()
        }
    }

    /** What happens if nobody answers. */
    fun next(ring: Ring, item: Item): String? {
        val level = Rules.levelOf(item)
        fun at(minutes: Long) = Words.time(ring.at.plusMinutes(minutes).toLocalTime())
        return when (ring.stage) {
            Stage.CALL -> if (level == Level.QUIET) "This is the only call" else "Rings again at ${at(Ladder.AGAIN)}"
            Stage.CALL_AGAIN -> if (level == Level.RELENTLESS) "Full alarm at ${at(Ladder.THIRD - Ladder.AGAIN)}" else "Last call at ${at(Ladder.THIRD - Ladder.AGAIN)}"
            Stage.THIRD_CALL -> "That was the last call"
            Stage.FULL_ALARM -> if (ring.round < Ladder.ROUNDS) "Rings again at ${at(Ladder.ROUND + Ladder.GAP)}" else "Reminds you every half hour"
            else -> null
        }
    }

    /** How far up the ladder this is, of three. */
    fun step(stage: Stage): Int = when (stage) {
        Stage.CALL -> 1
        Stage.CALL_AGAIN -> 2
        Stage.THIRD_CALL, Stage.FULL_ALARM, Stage.REMINDER -> 3
        else -> 0
    }

    companion object {
        fun late(minutes: Long): String = when (minutes) {
            0L -> "Due now"
            1L -> "1 minute late"
            in 2..59 -> "$minutes minutes late"
            else -> "${Words.minutes(minutes.toInt())} late"
        }

        fun stage(stage: Stage): String = when (stage) {
            Stage.WAKE -> "Morning"
            Stage.HEADS_UP -> "Heads-up"
            Stage.CALL -> "First call"
            Stage.CALL_AGAIN -> "Second call"
            Stage.THIRD_CALL -> "Third call"
            Stage.FULL_ALARM -> "Full alarm"
            Stage.REMINDER -> "Reminder"
            Stage.NEXT_PART -> "Next part"
            Stage.TIME_UP -> "Time is up"
            Stage.SAVE -> "Evening save"
            Stage.CLOSE_DAY -> "Close the day"
            Stage.TEST -> "Test"
        }
    }
}
