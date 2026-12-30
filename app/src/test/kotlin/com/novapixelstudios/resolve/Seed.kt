package com.novapixelstudios.resolve

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import com.novapixelstudios.resolve.data.Backups
import com.novapixelstudios.resolve.planner.BigDay
import com.novapixelstudios.resolve.planner.Counts
import com.novapixelstudios.resolve.planner.Feel
import com.novapixelstudios.resolve.planner.Goal
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Jar
import com.novapixelstudios.resolve.planner.Level
import com.novapixelstudios.resolve.planner.Part
import com.novapixelstudios.resolve.planner.Proof
import com.novapixelstudios.resolve.planner.ProofKind
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Reason
import com.novapixelstudios.resolve.planner.SOMEDAY
import com.novapixelstudios.resolve.planner.Step
import com.novapixelstudios.resolve.planner.Target
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.util.DataSource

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
        graph.settings.update { it.copy(name = "Clint", welcomed = true, hours = it.hours.copy(restDays = setOf(DayOfWeek.SUNDAY)), seen = it.seen + setOf("tour", "ring", "call", "sign", "pick", "focus", "answer", "ways", "streak", "weeks", "parts", "hours", "big-days")) }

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

    /** A whole year behind it: 2027, seen from its last evening, or from an earlier one. It is written as a backup, because that is the fastest way in. */
    suspend fun year(app: TestApp, last: LocalDate = LocalDate.of(2027, 12, 31)) {
        val from = LocalDate.of(2027, 1, 4)
        val quarter = Quarter.of(last)
        val random = kotlin.random.Random(4)
        val days = StringBuilder()
        val items = StringBuilder()
        var id = 1L
        fun ms(d: LocalDate, h: Int, m: Int) = d.toEpochDay() * 86_400_000 + (h * 60 + m) * 60_000L
        fun item(d: LocalDate, title: String, hour: Int, minutes: Int, must: Boolean, state: String, step: Long?, moves: Int = 0, reason: String? = null) {
            if (items.isNotEmpty()) items.append(',')
            val start = if (state == "DONE") ms(d, hour, 5) else null
            items.append("""{"id":${id++},"day":${d.toEpochDay()},"title":"$title","start":${hour * 60},"minutes":$minutes,"must":$must,"level":"FIRM","state":"$state","moves":$moves,"laters":0,"pausedMs":0,"addedMinutes":0""")
            if (step != null) items.append(""","stepId":$step""")
            if (reason != null) items.append(""","reason":"$reason"""")
            if (start != null) items.append(""","startedAt":$start,"answeredAt":${start + minutes * 60_000L},"tookMinutes":$minutes""") else if (state != "OPEN") items.append(""","answeredAt":${ms(d, 20, 0)}""")
            items.append('}')
        }
        var d = from
        while (d <= last) {
            val now = d == last
            val missed = !now && (random.nextInt(24) == 0) && !(d > LocalDate.of(2027, 5, 2) && d < LocalDate.of(2027, 6, 20))
            if (d.dayOfWeek != DayOfWeek.SUNDAY || now) {
                if (days.isNotEmpty()) days.append(',')
                days.append("""{"date":${d.toEpochDay()},"freeMinutes":360,"signedAt":${ms(d, 6, 5)}${if (missed || now) "" else ""","closedAt":${ms(d, 21, 5)}"""},"rest":false}""")
                val busy = if (d.monthValue == 10) 2 else 0
                item(d, "Run 5 km", 6, 40, true, "DONE", 1)
                item(d, "Case study", 9, 70 + busy * 25, true, if (random.nextInt(12) == 0) "MOVED" else "DONE", 2, reason = null)
                item(d, "Reply to clients", 10, 30, false, "DONE", null)
                if (random.nextInt(3) > 0) item(d, "Edit video script", 14, 60, false, if (random.nextInt(10) < 6) "MOVED" else "DONE", null, reason = "OUT_OF_TIME")
                item(d, "Read 30 pages", 20, 45, true, if (missed || now) "OPEN" else if (random.nextInt(10) < 3) "DROPPED" else "DONE", 3, reason = if (missed || now) null else "TOO_TIRED")
            }
            d = d.plusDays(1)
        }
        item(LocalDate.of(2027, 8, 14), "Call the bank", 11, 6, false, "DONE", null, moves = 11)
        fun goal(n: Int, title: String, amount: Int, unit: String, done: Int) = """{"id":$n,"title":"$title","why":"","year":2027,"state":"ACTIVE"}""" to
            ("""{"id":$n,"goalId":$n,"title":"$amount $unit","amount":$amount,"unit":"$unit","year":2027,"quarter":${quarter.number},"startDay":${quarter.start.toEpochDay()},"endDay":${quarter.end.toEpochDay()},"state":"ACTIVE"}""" to """{"id":$n,"targetId":$n,"day":${last.toEpochDay() - 9},"amount":$done}""")
        val goals = if (quarter.number == 4) listOf(goal(1, "Half marathon", 36, "runs", 38), goal(2, "24 books", 6, "books", 6), goal(3, "New portfolio", 4, "case studies", 3), goal(4, "First client", 1, "clients", 1))
        else listOf(goal(1, "Half marathon", 36, "runs", 36), goal(2, "24 books", 6, "books", 7), goal(3, "New portfolio", 4, "case studies", 3))
        // Runs on three days, a case study on four, and reading every evening but Sunday.
        fun step(n: Int, target: Int?, title: String, minutes: Int, days: Int, counts: String) = """{"id":$n,"targetId":$target,"title":"$title","minutes":$minutes,"days":$days,"must":true,"level":"FIRM","proof":"NONE","counts":"$counts","fromDay":${from.toEpochDay()},"stopped":false}"""
        val steps = listOf(step(1, 1, "Run 5 km", 40, 42, "EACH_TIME"), step(2, 3, "Case study", 70, 23, "WHEN_FINISHED"), step(3, 2, "Read 30 pages", 45, 63, "WHEN_FINISHED"), step(4, null, "Reply to clients", 30, 31, "EACH_TIME")).joinToString(",")
        val text = """{"version":2,"savedAt":1,"settings":{"wake":360,"sleep":1380,"close":1260,"restDays":64,"freeMinutes":360,"theme":"DARK","sound":true,"vibrate":true,"name":"Clint","wakeAlarm":false,"plainAlarm":false},
            "goals":[${goals.joinToString(",") { it.first }}],"targets":[${goals.joinToString(",") { it.second.first }}],"gains":[${goals.joinToString(",") { it.second.second }}],"steps":[$steps],"days":[$days],"items":[$items]}"""
        app.now.time = last.atTime(19, 48, 8)
        val zip = java.io.ByteArrayOutputStream().also { out -> java.util.zip.ZipOutputStream(out).use { it.putNextEntry(java.util.zip.ZipEntry("data.json")); it.write(text.toByteArray()); it.closeEntry() } }
        app.graph.backups.restore(zip.toByteArray().inputStream())
        app.graph.settings.update { it.copy(seen = setOf("tour", "ring", "call", "sign", "pick", "focus", "answer", "ways", "streak", "weeks", "parts", "hours", "big-days")) }
    }

    /** Something for tomorrow, at an hour in which little gets done. After [year]. */
    suspend fun badHour(app: TestApp): Long =
        app.graph.store.add(Item(day = app.now.time.toLocalDate().plusDays(1), title = "Case study 4", start = LocalTime.of(14, 0), minutes = 60))

    /** A jar that has been running for a while. */
    suspend fun jar(app: TestApp) {
        app.graph.settings.update { it.copy(jar = Jar(on = true, each = 1000, to = "my brother", since = 0)) }
        val store = app.graph.store
        for (i in 0..3) {
            val id = store.add(Item(day = today.minusDays(3L + i), title = listOf("Read 30 pages", "Run 5 km", "Invoice for Tobi", "Call the bank")[i], start = LocalTime.of(9, 0), must = true))
            store.drop(id, Reason.FORGOT)
        }
    }

    /** A morning routine that has been running for seven minutes. */
    suspend fun routine(app: TestApp): Long {
        val store = app.graph.store
        val parts = listOf(Part("Water and stretch", 5), Part("Read ten pages", 10), Part("Plan the first must", 5), Part("Shower, no phone", 5))
        val id = store.add(Item(day = today, title = "Morning", start = LocalTime.of(16, 15), minutes = 25, parts = parts))
        app.now.time = today.atTime(16, 15)
        store.start(id)
        app.now.time = today.atTime(16, 22)
        return id
    }

    /** A call that keeps being moved, due now. */
    suspend fun moved(app: TestApp): Long {
        val store = app.graph.store
        store.done(id(app, "Edit video script"))
        return store.add(Item(day = today, title = "Call the bank", start = LocalTime.of(16, 20), minutes = 10, moves = 3))
    }

    /** A recording of seven seconds, as far as anyone can tell without playing it. */
    suspend fun voice(app: TestApp) {
        val file = File(Backups.voiceFolder(app).apply { mkdirs() }, "goal-1-1.m4a").apply { writeText("voice") }
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(file.path), ShadowMediaPlayer.MediaInfo(7_400, 0))
        app.graph.store.save(app.graph.store.goals().first().single { it.id == 1L }.copy(voice = file.name))
    }

    /** A phone that has a camera and a motion sensor, with the camera allowed. */
    fun senses(app: TestApp) {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        val sensors = shadowOf(app.getSystemService(SensorManager::class.java))
        sensors.addSensor(ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER))
        app.graph.settings.update { it.copy(stopCode = "4006381333931") }
    }

    /** An exam, a launch, a race and a birthday. */
    suspend fun bigDays(app: TestApp) {
        val store = app.graph.store
        val exam = store.save(BigDay(title = "Networks exam", date = today.plusDays(10), blocks = 6, minutes = 90))
        store.save(BigDay(title = "Portfolio goes live", date = today.plusDays(48), blocks = 8, minutes = 120))
        store.save(BigDay(title = "Half marathon", date = today.plusDays(117)))
        store.save(BigDay(title = "Mum’s birthday", date = today.plusDays(201)))
        for (i in 1..2) store.add(Item(day = today.plusDays(i * 2L), title = "Prepare: Networks exam", minutes = 90, bigDay = exam))
        store.done(store.add(Item(day = today, title = "Prepare: Networks exam", minutes = 90, bigDay = exam)))
        store.done(store.add(Item(day = today, title = "Prepare: Networks exam", minutes = 90, bigDay = exam)))
    }
}
