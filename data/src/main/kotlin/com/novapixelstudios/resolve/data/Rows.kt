package com.novapixelstudios.resolve.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.novapixelstudios.resolve.planner.BigDay
import com.novapixelstudios.resolve.planner.Counts
import com.novapixelstudios.resolve.planner.Day
import com.novapixelstudios.resolve.planner.Feel
import com.novapixelstudios.resolve.planner.Goal
import com.novapixelstudios.resolve.planner.GoalState
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Level
import com.novapixelstudios.resolve.planner.Proof
import com.novapixelstudios.resolve.planner.ProofKind
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Reason
import com.novapixelstudios.resolve.planner.Routine
import com.novapixelstudios.resolve.planner.State
import com.novapixelstudios.resolve.planner.Step
import com.novapixelstudios.resolve.planner.Stop
import com.novapixelstudios.resolve.planner.Target
import com.novapixelstudios.resolve.planner.TargetState
import com.novapixelstudios.resolve.planner.YearNote
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.serialization.Serializable

// The tables. Each row uses plain columns, so the same class can be written to the backup file as it is.
// Dates are days since 1970, times are minutes since midnight, and weekdays are bits with Monday first.

@Serializable
@Entity(tableName = "goal")
data class GoalRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val title: String,
    val why: String,
    val year: Int,
    val state: String,
    /** The file with the user's own voice. */
    val voice: String? = null,
)

@Serializable
@Entity(tableName = "target", indices = [Index("goalId")])
data class TargetRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val goalId: Long,
    val title: String,
    val amount: Double,
    val unit: String,
    val year: Int,
    val quarter: Int,
    val startDay: Long,
    val endDay: Long,
    val state: String,
)

@Serializable
@Entity(tableName = "step", indices = [Index("targetId")])
data class StepRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val targetId: Long? = null,
    val title: String,
    val minutes: Int,
    val days: Int,
    val start: Int? = null,
    val must: Boolean,
    val level: String,
    val proof: String,
    val proofUnit: String? = null,
    val counts: String,
    val fromDay: Long,
    val dueDay: Long? = null,
    val finishedDay: Long? = null,
    val stopped: Boolean,
    @ColumnInfo(defaultValue = "SWIPE") val stop: String = "SWIPE",
    /** The parts of a routine, one a line: "10 Read ten pages". */
    val parts: String? = null,
)

@Serializable
@Entity(tableName = "day")
data class DayRow(
    @PrimaryKey val date: Long,
    val freeMinutes: Int,
    val signedAt: Long? = null,
    val closedAt: Long? = null,
    val rest: Boolean,
)

@Serializable
@Entity(tableName = "item", indices = [Index("day"), Index("stepId"), Index("state"), Index("bigDay")])
data class ItemRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val day: Long,
    val title: String,
    val start: Int? = null,
    val minutes: Int,
    val must: Boolean,
    val level: String,
    val state: String,
    val reason: String? = null,
    val moves: Int,
    val stepId: Long? = null,
    val movedFrom: Long? = null,
    val movedTo: Long? = null,
    val laters: Int,
    val callAt: String? = null,
    val startedAt: Long? = null,
    val pausedAt: Long? = null,
    val pausedMs: Long,
    val addedMinutes: Int,
    val answeredAt: Long? = null,
    val tookMinutes: Int? = null,
    @ColumnInfo(defaultValue = "SWIPE") val stop: String = "SWIPE",
    val parts: String? = null,
    val bigDay: Long? = null,
)

@Serializable
@Entity(tableName = "proof")
data class ProofRow(
    @PrimaryKey val itemId: Long,
    val number: Double? = null,
    val unit: String? = null,
    val note: String? = null,
    val photo: String? = null,
    val feel: String? = null,
)

/** One step a target's number went up by. */
@Serializable
@Entity(tableName = "gain", indices = [Index("targetId"), Index("itemId")])
data class GainRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val targetId: Long,
    val itemId: Long? = null,
    val stepId: Long? = null,
    val day: Long,
    val amount: Double,
)

/** One line of the alarm log: when it was due, when it really rang, and what the answer was. */
@Serializable
@Entity(tableName = "ring", indices = [Index("itemId"), Index("due")])
data class RingRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val itemId: Long? = null,
    val title: String,
    val stage: String,
    val round: Int,
    val loud: Boolean,
    val due: Long,
    val rang: Long,
    val answeredAt: Long? = null,
    val answer: String? = null,
)

/** What is kept about a year itself. */
@Serializable
@Entity(tableName = "year")
data class YearRow(
    @PrimaryKey val year: Int,
    val letter: String,
    val sealedAt: Long? = null,
    val signedAt: Long? = null,
)

@Serializable
@Entity(tableName = "bigday")
data class BigDayRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val title: String,
    val date: Long,
    val blocks: Int,
    val minutes: Int,
)

// ---- to and from the planner's types

internal val LocalTime.minuteOfDay: Int get() = hour * 60 + minute
internal fun timeOf(minute: Int): LocalTime = LocalTime.of(minute / 60, minute % 60)
internal fun dateOf(day: Long): LocalDate = LocalDate.ofEpochDay(day)
internal fun Set<DayOfWeek>.toBits(): Int = sumOf { 1 shl (it.value - 1) }
internal fun daysOf(bits: Int): Set<DayOfWeek> = DayOfWeek.entries.filter { bits and (1 shl (it.value - 1)) != 0 }.toSet()

/** Reads an enum by name. A name from a newer version falls back instead of failing. */
internal inline fun <reified E : Enum<E>> named(name: String?, or: E): E = enumValues<E>().firstOrNull { it.name == name } ?: or
internal inline fun <reified E : Enum<E>> namedOrNull(name: String?): E? = enumValues<E>().firstOrNull { it.name == name }

internal fun GoalRow.model() = Goal(id, title, why, year, named(state, GoalState.ACTIVE), voice)
internal fun Goal.row() = GoalRow(id, title, why, year, state.name, voice)

internal fun TargetRow.model() =
    Target(id, goalId, title, amount, unit, Quarter(year, quarter), dateOf(startDay), dateOf(endDay), named(state, TargetState.ACTIVE))

internal fun Target.row() =
    TargetRow(id, goalId, title, amount, unit, quarter.year, quarter.number, start.toEpochDay(), end.toEpochDay(), state.name)

internal fun StepRow.model() = Step(
    id, targetId, title, minutes, daysOf(days), start?.let(::timeOf), must, named(level, Level.FIRM), named(proof, ProofKind.NONE), proofUnit,
    named(counts, Counts.EACH_TIME), dateOf(fromDay), dueDay?.let(::dateOf), finishedDay?.let(::dateOf), stopped, named(stop, Stop.SWIPE), Routine.read(parts),
)

internal fun Step.row() = StepRow(
    id, targetId, title, minutes, days.toBits(), start?.minuteOfDay, must, level.name, proof.name, proofUnit,
    counts.name, from.toEpochDay(), due?.toEpochDay(), finishedOn?.toEpochDay(), stopped, stop.name, Routine.write(parts),
)

internal fun DayRow.model() = Day(dateOf(date), freeMinutes, signedAt, closedAt, rest)
internal fun Day.row() = DayRow(date.toEpochDay(), freeMinutes, signedAt, closedAt, rest)

internal fun ItemRow.model() = Item(
    id, dateOf(day), title, start?.let(::timeOf), minutes, must, named(level, Level.FIRM), named(state, State.OPEN), namedOrNull<Reason>(reason), moves,
    stepId, movedFrom, movedTo, laters, callAt?.let(LocalDateTime::parse), startedAt, pausedAt, pausedMs, addedMinutes, answeredAt, tookMinutes,
    named(stop, Stop.SWIPE), Routine.read(parts), bigDay,
)

internal fun Item.row() = ItemRow(
    id, day.toEpochDay(), title, start?.minuteOfDay, minutes, must, level.name, state.name, reason?.name, moves,
    stepId, movedFrom, movedTo, laters, callAt?.toString(), startedAt, pausedAt, pausedMs, addedMinutes, answeredAt, tookMinutes,
    stop.name, Routine.write(parts), bigDay,
)

internal fun ProofRow.model() = Proof(itemId, number, unit, note, photo, namedOrNull<Feel>(feel))
internal fun Proof.row() = ProofRow(itemId, number, unit, note, photo, feel?.name)

internal fun YearRow.model() = YearNote(year, letter, sealedAt, signedAt)
internal fun YearNote.row() = YearRow(year, letter, sealedAt, signedAt)

internal fun BigDayRow.model() = BigDay(id, title, dateOf(date), blocks, minutes)
internal fun BigDay.row() = BigDayRow(id, title, date.toEpochDay(), blocks, minutes)
