package com.novapixelstudios.resolve

import com.novapixelstudios.resolve.planner.Counts
import com.novapixelstudios.resolve.planner.Feel
import com.novapixelstudios.resolve.planner.Goal
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Level
import com.novapixelstudios.resolve.planner.Proof
import com.novapixelstudios.resolve.planner.ProofKind
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Reason
import com.novapixelstudios.resolve.planner.SOMEDAY
import com.novapixelstudios.resolve.planner.Step
import com.novapixelstudios.resolve.planner.Target
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first

/** The day from the design: Tuesday 9 February 2027 at 16:22, with three goals and five weeks behind it. */
object Seed {
    val today: LocalDate = LocalDate.of(2027, 2, 9)
    private val start = LocalDate.of(2027, 1, 4)
    private val end = LocalDate.of(2027, 3, 28)
    private val runDays = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY)

    /** The two days that were never closed. */
    private val open = setOf(LocalDate.of(2027, 1, 13), LocalDate.of(2027, 1, 27))

    /** With [signed] false it is 06:00, and the day is still to be picked. */
    suspend fun fill(app: TestApp, signed: Boolean = true) {
        val graph = app.graph
        val store = graph.store
        val now = app.now
        val follow = store.changed
        store.changed = {}
        graph.settings.update { it.copy(name = "Clint", welcomed = true, hours = it.hours.copy(restDays = setOf(DayOfWeek.SUNDAY)), seen = it.seen + setOf("tour", "ring", "call", "sign", "pick", "focus", "answer", "ways")) }

        now.time = start.atTime(5, 0)
        val q1 = Quarter(2027, 1)
        val half = store.plant(
            Goal(title = "Half marathon", why = "To finish what I start", year = 2027), Target(goalId = 0, title = "36 runs", amount = 36.0, unit = "runs", quarter = q1, start = start, end = end),
            Step(title = "Run 5 km", minutes = 40, days = runDays, start = LocalTime.of(6, 30), must = true, level = Level.RELENTLESS, proof = ProofKind.NUMBER, proofUnit = "km", from = start),
        )
        val portfolio = store.plant(
            Goal(title = "New portfolio", why = "So the work speaks first", year = 2027), Target(goalId = 0, title = "Four case studies", amount = 4.0, unit = "case studies", quarter = q1, start = start, end = end),
        )
        val books = store.plant(
            Goal(title = "24 books", why = "To write better", year = 2027), Target(goalId = 0, title = "Six books", amount = 6.0, unit = "books", quarter = q1, start = start, end = end),
            Step(title = "Read 30 pages", minutes = 45, days = DayOfWeek.entries.toSet(), start = LocalTime.of(19, 0), must = true, counts = Counts.WHEN_FINISHED, from = start),
        )
        fun study(n: Int, due: LocalDate) = Step(targetId = portfolio, title = if (n == 3) "Write case study 3" else "Case study $n", minutes = 90, days = if (n == 3) setOf(DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY) else emptySet(), start = LocalTime.of(9, 0), must = true, level = Level.RELENTLESS, counts = Counts.WHEN_FINISHED, from = start, due = due)
        val first = store.save(study(1, LocalDate.of(2027, 1, 17)))
        val second = store.save(study(2, LocalDate.of(2027, 1, 31)))
        val third = store.save(study(3, LocalDate.of(2027, 2, 14)))
        store.save(study(4, LocalDate.of(2027, 3, 14)))
        val clients = store.save(Step(title = "Reply to clients", minutes = 30, days = DayOfWeek.entries.take(5).toSet(), start = LocalTime.of(13, 0), from = start))
        val steps = store.steps().first()
        val run = steps.single { it.title == "Run 5 km" }
        val read = steps.single { it.title == "Read 30 pages" }

        val why = (List(12) { Reason.OUT_OF_TIME } + List(7) { Reason.TOO_TIRED } + List(5) { Reason.BLOCKED } + List(3) { Reason.TOO_BIG } + List(2) { Reason.FORGOT }).toMutableList()
        var runs = 0
        var day = start
        while (day < today) {
            if (day.dayOfWeek != DayOfWeek.SUNDAY) {
                val list = buildList {
                    if (day.dayOfWeek in runDays && runs < 10) { add(Item(day = day, title = run.title, start = run.start, minutes = 40, must = true, stepId = run.id)); runs++ }
                    if (day.dayOfWeek.value in setOf(2, 3, 5)) add(Item(day = day, title = "Write case study ${if (day < LocalDate.of(2027, 1, 18)) 1 else if (day < LocalDate.of(2027, 2, 1)) 2 else 3}", start = LocalTime.of(9, 0), minutes = 90, must = true, stepId = third))
                    add(Item(day = day, title = "Reply to clients", start = LocalTime.of(13, 0), minutes = 30, stepId = clients))
                    add(Item(day = day, title = "Clear the inbox", minutes = 20))
                    add(Item(day = day, title = read.title, start = read.start, minutes = 45, must = true, stepId = read.id))
                }
                now.time = day.atTime(6, 5)
                store.sign(day, list)
                for (item in store.items(day).first()) {
                    val at = item.start ?: LocalTime.of(20, 0)
                    if (item.title == "Clear the inbox") {
                        now.time = day.atTime(20, 30)
                        if (day in open) continue
                        if (why.isNotEmpty()) store.drop(item.id, why.removeAt(0)) else store.done(item.id)
                        continue
                    }
                    now.time = day.atTime(at)
                    store.start(item.id)
                    now.time = now.time.plusMinutes(when (item.title) { "Run 5 km" -> 36L; "Reply to clients" -> 27L; read.title -> 50L; else -> 125L })
                    store.done(item.id)
                }
            }
            day = day.plusDays(1)
        }
        now.time = LocalDate.of(2027, 1, 17).atTime(12, 0); store.finish(first)
        now.time = LocalDate.of(2027, 1, 31).atTime(12, 0); store.finish(second)
        for (d in listOf(20, 32, 39)) { now.time = LocalDate.of(2027, 1, 1).plusDays(d - 1L).atTime(21, 0); store.addGain(books, 1.0) }

        now.time = today.atTime(6, 0)
        if (!signed) {
            store.add(Item(day = today, title = "Edit video script", minutes = 60))
            store.add(Item(day = today, title = "Pay power bill", minutes = 10))
            store.add(Item(day = SOMEDAY, title = "Clear the inbox", minutes = 60, moves = 2))
            store.add(Item(day = SOMEDAY, title = "Update the CV", minutes = 45))
            store.changed = follow
            return follow()
        }

        // Today, up to 16:22.
        store.sign(
            today,
            listOf(
                Item(day = today, title = "Run 5 km", start = LocalTime.of(6, 30), minutes = 40, must = true, level = Level.RELENTLESS, stepId = run.id),
                Item(day = today, title = "Write case study 3", start = LocalTime.of(9, 0), minutes = 90, must = true, level = Level.RELENTLESS, stepId = third),
                Item(day = today, title = "Reply to clients", start = LocalTime.of(13, 0), minutes = 30, stepId = clients),
                Item(day = today, title = "Pay power bill", start = LocalTime.of(14, 0), minutes = 10),
                Item(day = today, title = "Edit video script", start = LocalTime.of(16, 0), minutes = 60, stepId = steps.single { it.title == "Case study 4" }.id),
                Item(day = today, title = "Read 30 pages", start = LocalTime.of(19, 0), minutes = 45, must = true, level = Level.RELENTLESS, stepId = read.id),
            ),
        )
        val byName = store.items(today).first().associateBy { it.title }
        suspend fun did(title: String, from: LocalTime, minutes: Long) {
            now.time = today.atTime(from); store.start(byName.getValue(title).id)
            now.time = now.time.plusMinutes(minutes); store.done(byName.getValue(title).id)
        }
        did("Run 5 km", LocalTime.of(6, 30), 31)
        store.keep(Proof(byName.getValue("Run 5 km").id, 5.2, "km", feel = Feel.RIGHT))
        did("Write case study 3", LocalTime.of(9, 6), 96)
        did("Reply to clients", LocalTime.of(13, 0), 26)
        now.time = today.atTime(14, 5)
        store.move(byName.getValue("Pay power bill").id, today.plusDays(1), Reason.BLOCKED)
        now.time = today.atTime(16, 0, 12)
        store.start(byName.getValue("Edit video script").id)
        now.time = today.atTime(6, 1)
        store.add(Item(day = today.plusDays(1), title = "Call landlord", start = LocalTime.of(10, 0), minutes = 15))
        now.time = today.atTime(16, 22)
        check(half > 0)
        store.changed = follow
        follow()
    }

    /** Signs the day the way the design has it. */
    suspend fun sign(app: TestApp) {
        val store = app.graph.store
        val steps = store.steps().first().filter { it.runsOn(today) }
        store.sign(today, store.items(today).first() + steps.map { Item(day = today, title = it.title, start = it.start, minutes = it.minutes, must = it.must, level = it.level, stepId = it.id) })
    }

    suspend fun id(app: TestApp, title: String): Long = app.graph.store.items(today).first().single { it.title == title }.id
}
