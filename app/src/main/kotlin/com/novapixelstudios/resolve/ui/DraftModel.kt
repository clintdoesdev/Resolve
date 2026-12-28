package com.novapixelstudios.resolve.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.novapixelstudios.resolve.planner.Candidate
import com.novapixelstudios.resolve.planner.Drafter
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Problem
import com.novapixelstudios.resolve.planner.Rules
import com.novapixelstudios.resolve.planner.Why
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.combine

/** One thing that could be on the day, with what the user decided about it. */
@Stable
class DraftLine(val key: String, item: Item, val why: Why, picked: Boolean) {
    var item by mutableStateOf(item)
        internal set
    var picked by mutableStateOf(picked)
        internal set
}

/**
 * A day before it is signed. The app fills it in from the plan, the user changes it, and nothing is written until the
 * glass is pulled up. New things that are added on the way join the list without touching those choices.
 */
@Stable
class DraftModel(private val shell: Shell, val date: LocalDate) {
    val lines = mutableStateListOf<DraftLine>()
    var free by mutableIntStateOf(shell.settings.freeMinutes)
        private set
    var ready by mutableStateOf(false)
        private set
    var signed by mutableStateOf(false)
        private set
    var accepted by mutableStateOf(false)

    val picked: List<Item> get() = lines.filter { it.picked }.map { it.item }
    val musts: List<Item> get() = picked.filter { it.must }.sortedBy { it.start }
    val others: List<Item> get() = picked.filter { !it.must }
    val minutes: Int get() = picked.sumOf { it.minutes }
    val over: Int get() = (minutes - free).coerceAtLeast(0)
    val problems: List<Problem> get() = Rules.problems(picked, free)
    val canSign: Boolean get() = ready && !signed && problems.all { it is Problem.TooMuch && accepted }

    suspend fun follow() {
        val store = shell.store
        combine(store.day(date), store.items(date), store.someday(), store.steps(), store.aims()) { day, items, someday, steps, aims ->
            val rest = shell.settings.hours.restsOn(date, day)
            free = day.freeMinutes
            signed = day.signed
            Drafter.draft(
                date, day.freeMinutes, items.filter { !it.state.answered }, steps,
                paceOf = { id -> aims.firstOrNull { it.target.id == id }?.pace(date) }, someday = someday, rest = rest,
            )
        }.collect(::merge)
    }

    private fun merge(candidates: List<Candidate>) {
        val old = lines.associateBy { it.key }
        val next = candidates.map { c ->
            val key = if (c.item.id != 0L) "item-${c.item.id}" else "step-${c.item.stepId}"
            old[key]?.also { line ->
                // The words can change elsewhere. The choices made here stay.
                line.item = c.item.copy(must = line.item.must, start = line.item.start ?: c.item.start)
            } ?: DraftLine(key, c.item, c.why, c.picked)
        }
        lines.clear()
        lines.addAll(next)
        ready = true
    }

    fun toggle(line: DraftLine) {
        line.picked = !line.picked
        if (!line.picked) line.item = line.item.copy(must = false)
        accepted = false
    }

    /** Returns what is missing before this can be a must: a free place, or a start time. */
    fun toggleMust(line: DraftLine): Missing? {
        if (line.item.must) { line.item = line.item.copy(must = false); return null }
        if (musts.size >= Rules.MUSTS) return Missing.PLACE
        if (line.item.start == null) return Missing.TIME
        line.picked = true
        line.item = line.item.copy(must = true)
        return null
    }

    fun setTime(line: DraftLine, time: LocalTime, must: Boolean = false) {
        line.item = line.item.copy(start = time, must = must || line.item.must)
        line.picked = true
    }

    enum class Missing { PLACE, TIME }
}

@Composable
fun Shell.draft(date: LocalDate): DraftModel {
    val model = drafts.getOrPut(date) { DraftModel(this, date) }
    LaunchedEffect(model) { model.follow() }
    return model
}
