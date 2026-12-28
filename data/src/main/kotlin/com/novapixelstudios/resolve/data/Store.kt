package com.novapixelstudios.resolve.data

import android.content.Context
import androidx.room3.withWriteTransaction
import com.novapixelstudios.resolve.planner.BigDay
import com.novapixelstudios.resolve.planner.Counts
import com.novapixelstudios.resolve.planner.Day
import com.novapixelstudios.resolve.planner.DayWork
import com.novapixelstudios.resolve.planner.Goal
import com.novapixelstudios.resolve.planner.GoalState
import com.novapixelstudios.resolve.planner.History
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Pace
import com.novapixelstudios.resolve.planner.Plan
import com.novapixelstudios.resolve.planner.Prep
import com.novapixelstudios.resolve.planner.Proof
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Reason
import com.novapixelstudios.resolve.planner.Replan
import com.novapixelstudios.resolve.planner.Ring
import com.novapixelstudios.resolve.planner.RuleBroken
import com.novapixelstudios.resolve.planner.Rules
import com.novapixelstudios.resolve.planner.SOMEDAY
import com.novapixelstudios.resolve.planner.Say
import com.novapixelstudios.resolve.planner.Stage
import com.novapixelstudios.resolve.planner.State
import com.novapixelstudios.resolve.planner.Step
import com.novapixelstudios.resolve.planner.Target
import com.novapixelstudios.resolve.planner.TargetState
import com.novapixelstudios.resolve.planner.Way
import com.novapixelstudios.resolve.planner.YearNote
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** A target with everything a screen needs to talk about it. */
data class Aim(val goal: Goal, val target: Target, val done: Double, val steps: List<Step>) {
    fun pace(today: LocalDate): Pace = Pace.of(target, done, today)
}

/**
 * The only way in to the database. Every change goes through [Rules], in one transaction, so a rule can not be broken
 * by a crash half way. [changed] runs after each one, which is how the alarms follow the plan.
 */
class Store internal constructor(private val db: ResolveDatabase, private val settings: SettingsStore, val now: Now) {
    private val t = db.tables()
    var changed: suspend () -> Unit = {}

    private suspend fun <R> write(block: suspend () -> R): R {
        val result = db.withWriteTransaction { block() }
        changed()
        return result
    }

    // ---- looking

    fun day(date: LocalDate): Flow<Day> = t.day(date.toEpochDay()).map { it?.model() ?: blank(date) }
    fun days(from: LocalDate, to: LocalDate): Flow<List<Day>> = t.days(from.toEpochDay(), to.toEpochDay()).map { rows -> rows.map { it.model() } }
    fun items(date: LocalDate): Flow<List<Item>> = t.items(date.toEpochDay()).map { rows -> rows.map { it.model() } }
    fun items(from: LocalDate, to: LocalDate): Flow<List<Item>> = t.itemsBetween(from.toEpochDay(), to.toEpochDay()).map { rows -> rows.map { it.model() } }
    fun item(id: Long): Flow<Item?> = t.watch(id).map { it?.model() }
    /** Where the moved items of a day went. */
    fun movedTo(date: LocalDate): Flow<Map<Long, LocalDate>> =
        t.copies(date.toEpochDay(), date.toEpochDay()).map { rows -> rows.associate { it.fromId to dateOf(it.day) } }
    fun someday(): Flow<List<Item>> = items(SOMEDAY).map { list -> list.filter { !it.state.answered } }

    /** Open items from days that are over. They still need an answer. */
    fun leftOpen(before: LocalDate): Flow<List<Item>> = t.leftOpen(before.toEpochDay()).map { rows -> rows.map { it.model() } }
    fun running(): Flow<Item?> = t.watchRunning().map { it?.model() }
    fun firstSigned(): Flow<LocalDate?> = t.firstSigned().map { it?.let(::dateOf) }

    /** How every day went, up to [today]. */
    fun history(today: LocalDate): Flow<History> =
        combine(t.firstSigned(), t.days(0, today.toEpochDay()), t.work(today.toEpochDay()), settings.flow.map { it.hours }.distinctUntilChanged()) { first, days, work, hours ->
            History(today, first?.let(::dateOf)?.takeIf { it <= today }, days.map { it.model() }, work.map { DayWork(dateOf(it.day), it.items, it.open, it.done, it.minutes, it.musts, it.kept) }, hours)
        }

    /** The days on which each step was done, one for every time. */
    fun did(): Flow<Map<Long, List<LocalDate>>> = t.did().map { rows -> rows.groupBy({ it.stepId }, { dateOf(it.day) }) }
    fun doneBetween(from: LocalDateTime, to: LocalDateTime): Flow<Int> = t.doneBetween(now.msAt(from), now.msAt(to))
    fun year(year: Int): Flow<YearNote> = t.year(year).map { it?.model() ?: YearNote(year) }
    fun bigDays(): Flow<List<BigDay>> = t.bigDays().map { rows -> rows.map { it.model() } }

    /** Everything that prepares for a big day, by its id. */
    fun prep(): Flow<Map<Long, List<Item>>> = t.prep().map { rows -> rows.map { it.model() }.groupBy { it.bigDay!! } }
    fun goals(): Flow<List<Goal>> = t.goals().map { rows -> rows.map { it.model() } }
    fun steps(): Flow<List<Step>> = t.steps().map { rows -> rows.map { it.model() } }
    fun proof(itemId: Long): Flow<Proof?> = t.proof(itemId).map { it?.model() }
    fun proofs(): Flow<Map<Long, Proof>> = t.proofs().map { rows -> rows.associate { it.itemId to it.model() } }
    fun gains(): Flow<List<GainRow>> = t.gains()
    fun rings(limit: Int = 200): Flow<List<RingRow>> = t.rings(limit)

    /** Every target with its goal, its number and its steps. */
    fun aims(): Flow<List<Aim>> = combine(t.goals(), t.targets(), t.steps(), t.sums()) { goals, targets, steps, sums ->
        val goalOf = goals.associate { it.id to it.model() }
        val sumOf = sums.associate { it.targetId to it.total }
        val stepsOf = steps.map { it.model() }.groupBy { it.targetId }
        targets.mapNotNull { row ->
            val goal = goalOf[row.goalId] ?: return@mapNotNull null
            Aim(goal, row.model(), sumOf[row.id] ?: 0.0, stepsOf[row.id].orEmpty())
        }
    }

    private fun blank(date: LocalDate) = Day(date, freeMinutes = settings.now.freeMinutes)
    private suspend fun dayOf(date: LocalDate) = t.oneDay(date.toEpochDay())?.model() ?: blank(date)
    private suspend fun itemsOn(date: LocalDate) = t.itemsOn(date.toEpochDay()).map { it.model() }
    private suspend fun need(id: Long) = t.item(id)?.model() ?: throw RuleBroken("This item is gone")

    // ---- one item

    /** Adds something to a day. A signed day takes additions, and a closed one opens again. */
    suspend fun add(item: Item): Long = write {
        val day = dayOf(item.day)
        if (item.must && itemsOn(item.day).count { it.must } >= Rules.MUSTS) throw RuleBroken("That day has three musts already")
        if (day.closed) t.put(day.copy(closedAt = null).row())
        t.add(item.copy(id = 0).row())
    }

    /** Changes what is still open: its words, time, length or level. Changing the day is a move, not an edit. */
    suspend fun edit(item: Item) = write {
        val old = need(item.id)
        if (old.state.answered) throw RuleBroken("\"${old.title}\" already has an answer")
        val day = dayOf(old.day)
        if (item.day != old.day && !Rules.canRemove(day)) throw RuleBroken("\"${old.title}\" is on a signed day. Move it")
        val again = item.start != old.start
        t.update(item.copy(state = old.state, laters = if (again) 0 else old.laters, callAt = if (again) null else old.callAt).row())
    }

    suspend fun remove(id: Long) = write {
        val item = need(id)
        Rules.checkRemove(dayOf(item.day).takeIf { item.day != SOMEDAY }, item)
        t.deleteItem(id)
    }

    /** Starts the timer. Only one thing runs at a time, so anything else that was running is paused. */
    suspend fun start(id: Long, at: Long = now.ms()): Item = write {
        t.running().map { it.model() }.filter { it.id != id && !it.paused }.forEach { t.update(Rules.pause(it, at).row()) }
        val old = need(id)
        val item = if (old.state == State.RUNNING) Rules.resume(old, at) else Rules.start(old, at)
        t.update(item.row())
        t.answerRings(id, at, START)
        item
    }

    suspend fun pause(id: Long) = write { t.update(Rules.pause(need(id), now.ms()).row()) }
    suspend fun extend(id: Long, minutes: Int = 15) = write {
        t.update(Rules.extend(need(id), minutes).row())
        t.answerRings(id, now.ms(), MORE)
    }

    suspend fun putOff(id: Long, at: Long = now.ms()): Item = write {
        val item = Rules.putOff(need(id), now.localAt(at))
        t.update(item.row())
        t.answerRings(id, at, LATER)
        item
    }

    suspend fun done(id: Long): Item = write {
        val at = now.ms()
        val item = Rules.done(need(id), at)
        t.update(item.row())
        t.answerRings(id, at, DONE)
        count(item, null)
        closeIfDone(item.day, at)
        item
    }

    suspend fun drop(id: Long, reason: Reason) = write {
        val at = now.ms()
        val item = Rules.drop(need(id), reason, at)
        t.update(item.row())
        t.answerRings(id, at, DROPPED)
        closeIfDone(item.day, at)
    }

    /** Moves an item to a later day and returns the copy that waits there. */
    suspend fun move(id: Long, to: LocalDate, reason: Reason, minutes: Int? = null): Item = write { moveNow(need(id), to, reason, minutes) }

    private suspend fun moveNow(item: Item, to: LocalDate, reason: Reason, minutes: Int? = null): Item {
        val at = now.ms()
        val (old, copy) = Rules.move(item, to, reason, at, minutes = minutes ?: item.minutes)
        val newId = t.add(copy.row())
        t.update(old.copy(movedTo = newId).row())
        t.answerRings(item.id, at, MOVED)
        val there = dayOf(to)
        if (there.closed) t.put(there.copy(closedAt = null).row())
        closeIfDone(item.day, at)
        return copy.copy(id = newId)
    }

    /** Takes back the last answer. The copy of a moved item goes with it, unless it was already worked on. */
    suspend fun undo(id: Long) = write {
        val item = need(id)
        item.movedTo?.let { copyId ->
            val copy = t.item(copyId)?.model()
            if (copy != null) {
                if (copy.state != State.OPEN) throw RuleBroken("\"${item.title}\" was already picked up on its new day")
                t.deleteItem(copyId)
            }
        }
        t.deleteGainsOf(id)
        t.deleteProof(id)
        t.update(Rules.undo(item).row())
        val day = dayOf(item.day)
        if (day.closed) t.put(day.copy(closedAt = null).row())
    }

    suspend fun keep(proof: Proof) = write {
        t.put(proof.row())
        count(need(proof.itemId), proof.number)
    }

    /** Adds what a done item is worth to its target. */
    private suspend fun count(item: Item, number: Double?) {
        val step = item.stepId?.let { t.step(it)?.model() } ?: return
        val target = step.targetId ?: return
        val amount = when (step.counts) {
            Counts.EACH_TIME -> 1.0
            Counts.LOGGED_NUMBER -> number ?: return
            Counts.WHEN_FINISHED -> return
        }
        t.deleteGainsOf(item.id)
        t.add(GainRow(0, target, item.id, step.id, item.day.toEpochDay(), amount))
    }

    // ---- one day

    /** Signs a day: [picked] is the list as it was agreed, with its musts. What was not picked and not saved is left out. */
    suspend fun sign(date: LocalDate, picked: List<Item>, acceptTooMuch: Boolean = false): Day = write {
        val day = Rules.sign(dayOf(date), picked, now.ms(), acceptTooMuch)
        val keep = picked.map { it.id }.toSet()
        itemsOn(date).filter { it.id !in keep }.forEach { unpicked ->
            // Taken off before signing: a step comes back by itself, anything else waits without a date.
            if (unpicked.stepId != null) t.deleteItem(unpicked.id) else t.update(unpicked.copy(day = SOMEDAY, must = false).row())
        }
        picked.forEach { item ->
            val row = item.copy(day = date).row()
            if (item.id == 0L) t.add(row) else t.update(row)
        }
        t.put(day.row())
        day
    }

    private suspend fun closeIfDone(date: LocalDate, at: Long) {
        val day = dayOf(date)
        val items = itemsOn(date)
        if (day.signed && !day.closed && items.isNotEmpty() && Rules.canClose(items)) t.put(Rules.close(day, items, at).row())
    }

    suspend fun setFree(date: LocalDate, minutes: Int) = write { t.put(dayOf(date).copy(freeMinutes = minutes).row()) }

    suspend fun setRest(date: LocalDate, rest: Boolean) = write {
        if (!Rules.canRest(date, now.today())) throw RuleBroken("Rest is planned before the day starts")
        t.put(dayOf(date).copy(rest = rest).row())
    }

    /** A rough day: the first [keep] stay, the rest go to [to]. Returns how many moved. */
    suspend fun shrink(date: LocalDate, keep: Int, to: LocalDate): Int = write {
        val rest = Rules.keepOrder(itemsOn(date)).drop(keep)
        val (stuck, free) = rest.partition { Rules.mustShrink(it) }
        free.forEach { moveNow(it, to, Reason.ROUGH_DAY) }
        // Moved three times already: it goes on at half the size.
        stuck.forEach { moveNow(it, to, Reason.ROUGH_DAY, minutes = halved(it.minutes)) }
        rest.size
    }

    // ---- goals

    suspend fun save(goal: Goal): Long = write { put(goal) }
    suspend fun save(target: Target): Long = write { put(target) }

    private suspend fun put(goal: Goal): Long {
        if (goal.id == 0L && t.allGoals().count { it.year == goal.year && it.state == GoalState.ACTIVE.name } >= Rules.YEAR_GOALS) {
            throw RuleBroken("Five goals a year is the limit. Let one go first")
        }
        return t.put(goal.row()).takeIf { it > 0 } ?: goal.id
    }

    private suspend fun put(target: Target): Long {
        val busy = t.allTargets().count { it.id != target.id && it.state == TargetState.ACTIVE.name && it.year == target.quarter.year && it.quarter == target.quarter.number }
        if (target.id == 0L && busy >= Rules.ACTIVE_TARGETS) throw RuleBroken("Three targets a quarter is the limit")
        return t.put(target.row()).takeIf { it > 0 } ?: target.id
    }

    /**
     * Puts a goal, its number for a quarter and its first step in the plan, all or nothing. With [stepsOf], the steps of an
     * earlier quarter go on and count for this one. Returns the new target.
     */
    suspend fun plant(goal: Goal, target: Target, step: Step? = null, stepsOf: Long? = null): Long = write {
        val goalId = put(goal)
        val id = put(target.copy(goalId = goalId))
        step?.let { t.put(it.copy(targetId = id).row()) }
        stepsOf?.let { hand(it, id) }
        id
    }

    /** The steps of one target go on under another one. */
    private suspend fun hand(from: Long, to: Long) =
        t.allSteps().filter { it.targetId == from && !it.model().finished }.forEach { t.put(it.copy(targetId = to, stopped = false)) }

    /** Follows one of the three ways out: the target and its steps change together. */
    suspend fun take(targetId: Long, way: Way) = write {
        val target = t.target(targetId)?.model() ?: throw RuleBroken("This target is gone")
        val gains = t.allGains().filter { it.targetId == targetId }
        val times = gains.filter { it.itemId != null }
        val plan = Replan.apply(
            way, target, t.allSteps().map { it.model() }.filter { it.targetId == targetId }, gains.sumOf { it.amount }, now.today(),
            perTime = if (times.isEmpty()) null else times.sumOf { it.amount } / times.size, rest = settings.now.hours.restDays,
        )
        t.put(plan.target.row())
        plan.steps.forEach { t.put(it.row()) }
    }

    /** Closes a target at the end of its quarter. A habit goes on after it landed. What is released stops. */
    suspend fun close(targetId: Long, state: TargetState) = write {
        val row = t.target(targetId) ?: return@write
        if (row.state != TargetState.ACTIVE.name) throw RuleBroken("This target is closed already")
        t.put(row.copy(state = state.name))
        if (state == TargetState.RELEASED) t.allSteps().filter { it.targetId == targetId }.forEach { t.put(it.copy(stopped = true)) }
    }

    /** What is left goes into the next quarter, with the same steps. Returns the new target. */
    suspend fun rollOver(targetId: Long): Long = write {
        val old = t.target(targetId)?.model() ?: throw RuleBroken("This target is gone")
        if (old.state != TargetState.ACTIVE) throw RuleBroken("This target is closed already")
        val left = (old.amount - t.allGains().filter { it.targetId == targetId }.sumOf { it.amount }).coerceAtLeast(1.0)
        t.put(old.copy(state = TargetState.ROLLED_OVER).row())
        val next = maxOf(old.quarter.next, Quarter.of(now.today()))
        val goal = t.goal(old.goalId)!!.model()
        // A new year gets its own goal, so the old year keeps its record.
        val goalId = if (goal.year == next.year) goal.id else put(goal.copy(id = 0, year = next.year))
        val id = put(Target(goalId = goalId, title = Say.amount(left, old.unit), amount = left, unit = old.unit, quarter = next, start = maxOf(next.start, now.today())))
        hand(targetId, id)
        id
    }

    suspend fun save(step: Step): Long = write { t.put(step.row()).takeIf { it > 0 } ?: step.id }

    /** Marks a step as finished for good, or not finished after all. */
    suspend fun finish(stepId: Long, finished: Boolean = true) = write {
        val step = t.step(stepId)?.model() ?: return@write
        t.put(step.copy(finishedOn = if (finished) now.today() else null).row())
        t.deleteFinishOf(stepId)
        if (finished && step.counts == Counts.WHEN_FINISHED && step.targetId != null) {
            t.add(GainRow(0, step.targetId!!, null, stepId, now.today().toEpochDay(), 1.0))
        }
    }

    /** Counts something that was done outside the plan. */
    suspend fun addGain(targetId: Long, amount: Double) = write { t.add(GainRow(0, targetId, null, null, now.today().toEpochDay(), amount)) }

    /** A step that was used stays in the history, and only stops coming back. */
    suspend fun deleteStep(id: Long) = write {
        val step = t.step(id)?.model() ?: return@write
        if (t.countOf(id) == 0) t.deleteStep(id) else t.put(step.copy(stopped = true).row())
    }

    suspend fun deleteGoal(id: Long) = write {
        t.allTargets().filter { it.goalId == id }.forEach { target ->
            t.allSteps().filter { it.targetId == target.id }.forEach { step ->
                if (t.countOf(step.id) == 0) t.deleteStep(step.id) else t.put(step.copy(targetId = null, stopped = true))
            }
            t.deleteGainsOfTarget(target.id)
            t.deleteTarget(target.id)
        }
        t.deleteGoal(id)
    }

    // ---- the year

    private suspend fun yearOf(year: Int) = t.oneYear(year)?.model() ?: YearNote(year)

    /** Keeps the letter to the last day of [year]. Once it is sealed, nobody changes it. */
    suspend fun writeLetter(year: Int, text: String, seal: Boolean = false) = write {
        val note = yearOf(year)
        if (note.sealed) throw RuleBroken("This letter is sealed")
        if (seal && text.isBlank()) throw RuleBroken("An empty letter needs no seal")
        t.put(note.copy(letter = text, sealedAt = if (seal) now.ms() else null).row())
    }

    /**
     * Signs a year with the goals it is for. [carry] are goals of an earlier year that come along, and [leave] are goals of
     * this one that it is not about after all: they stop, and stay in the record.
     */
    suspend fun signYear(year: Int, carry: List<Long>, leave: List<Long>) = write {
        leave.forEach { release(it) }
        carry.forEach { id ->
            val old = t.goal(id)?.model() ?: return@forEach
            if (old.year < year) carryOver(old, year)
        }
        t.put(yearOf(year).copy(signedAt = now.ms()).row())
    }

    private suspend fun release(goalId: Long) {
        val goal = t.goal(goalId) ?: return
        t.put(goal.copy(state = GoalState.RELEASED.name))
        t.allTargets().filter { it.goalId == goalId && it.state == TargetState.ACTIVE.name }.forEach { target ->
            t.put(target.copy(state = TargetState.RELEASED.name))
            t.allSteps().filter { it.targetId == target.id }.forEach { t.put(it.copy(stopped = true)) }
        }
    }

    /** A goal goes on in a new year: what is left of its last target rolls over, and one that landed starts again with the same number. */
    private suspend fun carryOver(goal: Goal, year: Int): Long? {
        if (t.allGoals().any { it.year == year && it.title == goal.title && it.state == GoalState.ACTIVE.name }) return null
        val last = t.allTargets().map { it.model() }.filter { it.goalId == goal.id }.maxByOrNull { it.quarter }
        val goalId = put(goal.copy(id = 0, year = year, state = GoalState.ACTIVE))
        if (last == null) return goalId
        val left = last.amount - t.allGains().filter { it.targetId == last.id }.sumOf { it.amount }
        val amount = if (left > 0) left else last.amount
        if (last.state == TargetState.ACTIVE) t.put(last.copy(state = if (left > 0) TargetState.ROLLED_OVER else TargetState.LANDED).row())
        val quarter = Quarter(year, 1)
        val id = put(Target(goalId = goalId, title = if (amount == last.amount) last.title else Say.amount(amount, last.unit), amount = amount, unit = last.unit, quarter = quarter, start = maxOf(quarter.start, minOf(now.today(), quarter.end))))
        hand(last.id, id)
        return goalId
    }

    // ---- big days

    suspend fun save(day: BigDay): Long = write { t.put(day.row()).takeIf { it > 0 } ?: day.id }

    /** What was planned for it on days that are not signed goes with it. The rest stays, without the link. */
    suspend fun deleteBigDay(id: Long) = write {
        t.prepOf(id).map { it.model() }.forEach { item ->
            if (item.state == State.OPEN && Rules.canRemove(dayOf(item.day))) t.deleteItem(item.id) else t.update(item.copy(bigDay = null).row())
        }
        t.deleteBigDay(id)
    }

    /** Puts work for a big day on the days that have room, until [BigDay.blocks] of them are planned or done. Returns the days it used. */
    suspend fun prepare(id: Long): List<LocalDate> = write {
        val day = t.bigDay(id)?.model() ?: throw RuleBroken("This day is gone")
        val today = now.today()
        val there = t.prepOf(id).map { it.model() }.count { it.state != State.MOVED && it.state != State.DROPPED }
        val load = t.openBetween(today.toEpochDay(), day.date.toEpochDay()).groupBy { it.day }.mapValues { (_, items) -> items.sumOf { it.minutes } }
        val hours = settings.now.hours
        val rests = t.allDays().filter { it.rest }.map { dateOf(it.date) }.toSet()
        Prep.spread(day, day.blocks - there, today, { load[it.toEpochDay()] ?: 0 }, { it in rests || hours.restsOn(it) }).onEach { date ->
            val on = dayOf(date)
            if (on.closed) t.put(on.copy(closedAt = null).row())
            t.add(Item(day = date, title = day.prep, minutes = day.minutes, bigDay = id).row())
        }
    }

    // ---- alerts

    /** What the alarms need for the next [ahead] days. */
    suspend fun plan(ahead: Long = 7, tests: List<LocalDateTime> = emptyList()): Plan {
        val s = settings.now
        val today = now.today()
        val items = t.openBetween(today.minusDays(1).toEpochDay(), today.plusDays(ahead).toEpochDay()).map { it.model() }
        val chain = if (s.eveningSave) history(today).first().chain else null
        return Plan(
            hours = s.hours,
            wakeAlarm = s.wakeAlarm,
            welcomed = s.welcomed,
            days = (-1L..ahead + 1).map { dayOf(today.plusDays(it)) },
            items = items,
            lastRings = items.mapNotNull { item -> t.lastRing(item.id)?.let { item.id to now.localAt(it) } }.toMap(),
            tests = tests,
            // With a spare link the chain holds, so there is nothing to save.
            atRisk = chain?.takeIf { it.spares == 0 }?.now ?: 0,
            week = (6L downTo 0L).map { chain?.on(today.minusDays(it))?.kind },
        )
    }

    /** The goal line under an item: "New portfolio, 2 of 4 done". */
    suspend fun lineOf(item: Item): String? {
        val target = item.stepId?.let { t.step(it) }?.targetId?.let { t.target(it) } ?: return null
        val goal = t.goal(target.goalId) ?: return null
        val done = t.allSums().firstOrNull { it.targetId == target.id }?.total ?: 0.0
        return "${goal.title}, ${Say.number(done)} of ${Say.number(target.amount)} done"
    }

    /** Writes a ring in the alarm log: when it was due, and when it really rang. */
    suspend fun log(ring: Ring, title: String, rang: Long) = log(RingRow(0, ring.itemId, title, ring.stage.name, ring.round, ring.loud, now.msAt(ring.at), rang))

    suspend fun log(row: RingRow) {
        t.add(row)
        t.forgetRings(before = row.rang - KEEP_LOG)
    }

    suspend fun answer(stage: Stage, answer: String) = t.answerStage(stage.name, now.ms(), answer)
    suspend fun lastRing(itemId: Long): Long? = t.lastRing(itemId)

    // ---- backup

    internal suspend fun export() = Backup(
        version = Backup.VERSION, savedAt = now.ms(), settings = settings.now.row(),
        goals = t.allGoals(), targets = t.allTargets(), steps = t.allSteps(), days = t.allDays(), items = t.allItems(),
        proofs = t.allProofs(), gains = t.allGains(), rings = t.allRings(), years = t.allYears(), bigDays = t.allBigDays(),
    )

    internal suspend fun restore(b: Backup) {
        write {
            t.clearGoals(); t.clearTargets(); t.clearSteps(); t.clearDays(); t.clearItems(); t.clearProofs(); t.clearGains(); t.clearRings()
            t.clearYears(); t.clearBigDays()
            t.restoreGoals(b.goals); t.restoreTargets(b.targets); t.restoreSteps(b.steps); t.restoreDays(b.days); t.restoreItems(b.items)
            t.restoreProofs(b.proofs); t.restoreGains(b.gains); t.restoreRings(b.rings)
            t.restoreYears(b.years); t.restoreBigDays(b.bigDays)
        }
        settings.update { b.settings.over(it) }
        changed()
    }

    fun close() = db.close()

    companion object {
        fun open(context: Context, settings: SettingsStore, now: Now = Now()) = Store(ResolveDatabase.open(context), settings, now)

        /** A store that forgets everything when it is closed: for the practice day, and for tests. */
        fun inMemory(context: Context, settings: SettingsStore, now: Now = Now()) = Store(ResolveDatabase.inMemory(context), settings, now)

        const val START = "Start"
        const val LATER = "10 min"
        const val MORE = "15 more"
        const val DONE = "Done"
        const val MOVED = "Moved"
        const val DROPPED = "Dropped"
        private const val KEEP_LOG = 90L * 24 * 60 * 60 * 1000

        fun halved(minutes: Int): Int = maxOf(5, minutes / 2 / 5 * 5)
    }
}
