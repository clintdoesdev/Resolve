package com.novapixelstudios.resolve.data

import android.content.Context
import android.util.AtomicFile
import com.novapixelstudios.resolve.planner.Hours
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.LinkKind
import com.novapixelstudios.resolve.planner.Plan
import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** An answer that was given before the first unlock, when the database was still closed. */
@Serializable
data class EarlyAnswer(val itemId: Long, val answer: String, val at: Long)

@Serializable
private data class PlanRow(
    val wake: Int = 360, val sleep: Int = 1350, val close: Int = 1260, val restDays: Int = 0,
    val wakeAlarm: Boolean = false,
    val up: Long? = null,
    val welcomed: Boolean = false,
    val days: List<DayRow> = emptyList(),
    val items: List<ItemRow> = emptyList(),
    val lines: Map<Long, String> = emptyMap(),
    val voices: Map<Long, String> = emptyMap(),
    val lastRings: Map<Long, Long> = emptyMap(),
    val tests: List<Long> = emptyList(),
    val atRisk: Int = 0,
    val week: List<String> = emptyList(),
    val log: List<RingRow> = emptyList(),
    val answers: List<EarlyAnswer> = emptyList(),
)

/** The plan as it was saved, with what happened while the database was closed. */
data class SavedPlan(
    val plan: Plan,
    /** The goal line of each item. */
    val lines: Map<Long, String> = emptyMap(),
    /** The recording of each item whose goal has one. */
    val voices: Map<Long, String> = emptyMap(),
    val log: List<RingRow> = emptyList(),
    val answers: List<EarlyAnswer> = emptyList(),
)

/**
 * The next week of the plan, in storage that opens before the first unlock.
 *
 * Android cancels every alarm when a phone shuts down. After a restart nobody has typed a PIN yet, so the database is
 * still locked, and this file is all there is to ring from.
 */
class PlanFile(context: Context, private val now: Now) {
    private val file = AtomicFile(File(context.createDeviceProtectedStorageContext().filesDir, "plan.json"))
    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    fun read(): SavedPlan {
        val row = try {
            json.decodeFromString(PlanRow.serializer(), file.readFully().decodeToString())
        } catch (_: Exception) {
            PlanRow()
        }
        return SavedPlan(
            plan = Plan(
                hours = Hours(timeOf(row.wake), timeOf(row.sleep), timeOf(row.close), daysOf(row.restDays)),
                wakeAlarm = row.wakeAlarm, up = row.up?.let(::dateOf), welcomed = row.welcomed,
                days = row.days.map { it.model() }, items = row.items.map { it.model() },
                lastRings = row.lastRings.mapValues { now.localAt(it.value) },
                tests = row.tests.map(now::localAt), atRisk = row.atRisk, week = row.week.map { namedOrNull<LinkKind>(it) },
            ),
            lines = row.lines, voices = row.voices, log = row.log, answers = row.answers,
        )
    }

    @Synchronized
    fun write(saved: SavedPlan) {
        val p = saved.plan
        val row = PlanRow(
            wake = p.hours.wake.minuteOfDay, sleep = p.hours.sleep.minuteOfDay, close = p.hours.close.minuteOfDay, restDays = p.hours.restDays.toBits(),
            wakeAlarm = p.wakeAlarm, up = p.up?.toEpochDay(), welcomed = p.welcomed, days = p.days.map { it.row() }, items = p.items.map { it.row() },
            lines = saved.lines, voices = saved.voices, lastRings = p.lastRings.mapValues { now.msAt(it.value) }, tests = p.tests.map(now::msAt), atRisk = p.atRisk, week = p.week.map { it?.name.orEmpty() },
            log = saved.log, answers = saved.answers,
        )
        // A phone that is full keeps the old file, and the alarms go on from there.
        val out = try { file.startWrite() } catch (_: IOException) { return }
        try {
            out.write(json.encodeToString(PlanRow.serializer(), row).encodeToByteArray())
            file.finishWrite(out)
        } catch (_: IOException) {
            file.failWrite(out)
        }
    }

    /** Reads, changes and writes in one go, so that two alarms in the same minute do not undo each other. */
    @Synchronized
    fun update(by: (SavedPlan) -> SavedPlan): SavedPlan = by(read()).also(::write)

    /** Changes one item in the file, for answers that come before the first unlock. */
    @Synchronized
    fun change(id: Long, answer: String, at: Long, by: (Item) -> Item): Item? {
        val saved = read()
        val item = saved.plan.items.firstOrNull { it.id == id } ?: return null
        val next = by(item)
        write(saved.copy(plan = saved.plan.copy(items = saved.plan.items.map { if (it.id == id) next else it }), answers = saved.answers + EarlyAnswer(id, answer, at)))
        return next
    }
}
