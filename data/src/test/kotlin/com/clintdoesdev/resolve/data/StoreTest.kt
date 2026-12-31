package com.clintdoesdev.resolve.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.clintdoesdev.resolve.planner.Counts
import com.clintdoesdev.resolve.planner.Goal
import com.clintdoesdev.resolve.planner.GoalState
import com.clintdoesdev.resolve.planner.Item
import com.clintdoesdev.resolve.planner.Level
import com.clintdoesdev.resolve.planner.Proof
import com.clintdoesdev.resolve.planner.Quarter
import com.clintdoesdev.resolve.planner.Reason
import com.clintdoesdev.resolve.planner.RuleBroken
import com.clintdoesdev.resolve.planner.SOMEDAY
import com.clintdoesdev.resolve.planner.Stage
import com.clintdoesdev.resolve.planner.State
import com.clintdoesdev.resolve.planner.Step
import com.clintdoesdev.resolve.planner.Target
import com.clintdoesdev.resolve.planner.TargetState
import com.clintdoesdev.resolve.planner.Way
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A clock that only moves when a test moves it. */
class FakeNow(var time: LocalDateTime) : Now() {
    override fun ms(): Long = time.toInstant(ZoneOffset.UTC).toEpochMilli()
    override fun zone(): ZoneId = ZoneOffset.UTC
}

@RunWith(RobolectricTestRunner::class)
class StoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val tuesday = LocalDate.of(2027, 2, 9)
    private val wednesday = tuesday.plusDays(1)
    private val now = FakeNow(tuesday.atTime(6, 0))
    private lateinit var settings: SettingsStore
    private lateinit var store: Store

    @Before
    fun open() {
        settings = SettingsStore(context)
        store = Store.inMemory(context, settings, now)
    }

    @After
    fun close() = store.close()

    private fun at(h: Int, m: Int = 0) { now.time = tuesday.atTime(h, m) }
    private fun item(title: String, start: Int? = null, minutes: Int = 30, must: Boolean = false, level: Level = Level.FIRM) =
        Item(day = tuesday, title = title, start = start?.let { LocalTime.of(it, 0) }, minutes = minutes, must = must, level = level)

    private suspend fun signed(vararg items: Item): List<Item> {
        store.sign(tuesday, items.toList())
        return store.items(tuesday).first()
    }

    @Test
    fun `a day from signing to resolved`() = runBlocking {
        val (study, bill) = signed(item("Write", 9, 90, must = true), item("Pay bill"))
        assertTrue(store.day(tuesday).first().signed)

        at(9, 5)
        store.start(study.id)
        assertEquals("Write", store.running().first()?.title)
        at(10, 39)
        assertEquals(94, store.done(study.id).tookMinutes)
        assertFalse(store.day(tuesday).first().closed)

        val copy = store.move(bill.id, wednesday, Reason.OUT_OF_TIME)
        assertTrue(store.day(tuesday).first().closed, "nothing is open any more")
        assertEquals(1, copy.moves)
        val old = store.item(bill.id).first()!!
        assertEquals(State.MOVED, old.state)
        assertEquals(copy.id, old.movedTo)
    }

    @Test
    fun `nothing leaves a signed day without an answer`() = runBlocking<Unit> {
        val loose = store.add(item("Loose"))
        store.remove(loose)
        val (kept) = signed(item("Kept"))
        assertFailsWith<RuleBroken> { store.remove(kept.id) }
        assertFailsWith<RuleBroken> { store.edit(kept.copy(day = wednesday)) }
        store.edit(kept.copy(title = "Kept, renamed", start = LocalTime.of(11, 0)))
        assertEquals("Kept, renamed", store.item(kept.id).first()?.title)
        assertEquals(1, store.items(tuesday).first().size)
    }

    @Test
    fun `today follows a step that gets another time or length`() = runBlocking<Unit> {
        val id = store.save(Step(title = "Read", minutes = 30, days = setOf(tuesday.dayOfWeek), start = LocalTime.of(19, 0), from = tuesday))
        val step = store.steps().first().single { it.id == id }
        val (read, on, own) = signed(item("Read", 19).copy(stepId = id), item("By hand", 20).copy(stepId = id, minutes = 10), item("On", 19).copy(stepId = id))
        store.start(on.id)
        suspend fun now(item: Item) = store.item(item.id).first()!!
        store.save(step.copy(start = LocalTime.of(21, 0), minutes = 45))
        assertEquals(LocalTime.of(21, 0) to 45, now(read).run { start to minutes })
        assertEquals(LocalTime.of(20, 0) to 10, now(own).run { start to minutes }, "what was changed by hand stays")
        assertEquals(LocalTime.of(19, 0) to 30, now(on).run { start to minutes }, "what has begun stays")
        at(20)
        store.save(step.copy(start = LocalTime.of(7, 0), minutes = 45))
        assertEquals(LocalTime.of(21, 0), now(read).start, "a time that is over counts from the next day on")
    }

    @Test
    fun `what is not picked waits without a date`() = runBlocking {
        val inbox = store.add(item("Clear the inbox"))
        val bill = store.add(item("Pay bill"))
        store.sign(tuesday, store.items(tuesday).first().filter { it.id == bill })
        assertEquals(listOf(bill), store.items(tuesday).first().map { it.id })
        assertEquals(listOf(inbox), store.someday().first().map { it.id })
        assertEquals(SOMEDAY, store.item(inbox).first()?.day)
    }

    @Test
    fun `adding to a closed day opens it again`() = runBlocking {
        val (a) = signed(item("A"))
        store.done(a.id)
        assertTrue(store.day(tuesday).first().closed)
        store.add(item("One more"))
        assertFalse(store.day(tuesday).first().closed)
    }

    @Test
    fun `a wrong tap is taken back completely`() = runBlocking {
        val (a, b) = signed(item("A"), item("B"))
        val copy = store.move(a.id, wednesday, Reason.TOO_TIRED)
        store.undo(a.id)
        assertEquals(State.OPEN, store.item(a.id).first()?.state)
        assertNull(store.item(copy.id).first(), "the copy is gone")
        store.done(a.id); store.done(b.id)
        store.undo(b.id)
        assertFalse(store.day(tuesday).first().closed)
    }

    @Test
    fun `only one timer runs`() = runBlocking {
        val (a, b) = signed(item("A"), item("B"))
        store.start(a.id)
        at(6, 10)
        store.start(b.id)
        assertEquals("B", store.running().first()?.title)
        assertTrue(store.item(a.id).first()!!.paused)
        at(6, 30)
        store.start(a.id)
        assertEquals(10 * Item.MINUTE, store.item(a.id).first()!!.workedMs(now.ms()))
    }

    @Test
    fun `done work counts towards its target in three ways`() = runBlocking {
        val goal = store.save(Goal(title = "Half marathon", year = 2027))
        suspend fun aim(title: String, counts: Counts): Pair<Long, Long> {
            val target = store.save(Target(goalId = goal, title = title, amount = 36.0, unit = title, quarter = Quarter(2027, 1)))
            return target to store.save(Step(targetId = target, title = title, from = tuesday, counts = counts))
        }
        val (runs, run) = aim("runs", Counts.EACH_TIME)
        val (pages, read) = aim("pages", Counts.LOGGED_NUMBER)
        val (studies, study) = aim("studies", Counts.WHEN_FINISHED)
        val items = signed(*listOf(run, read, study).map { item("Step $it").copy(stepId = it) }.toTypedArray())
        items.forEach { store.done(it.id) }
        store.keep(Proof(items[1].id, number = 32.0, unit = "pages"))
        store.finish(study)
        suspend fun done(id: Long) = store.aims().first().first { it.target.id == id }.done
        assertEquals(listOf(1.0, 32.0, 1.0), listOf(done(runs), done(pages), done(studies)))
        store.undo(items[0].id)
        store.finish(study, finished = false)
        assertEquals(listOf(0.0, 32.0, 0.0), listOf(done(runs), done(pages), done(studies)))
    }

    @Test
    fun `goals and targets have limits`() = runBlocking<Unit> {
        repeat(5) { store.save(Goal(title = "Goal $it", year = 2027)) }
        assertFailsWith<RuleBroken> { store.save(Goal(title = "One too many", year = 2027)) }
        store.save(Goal(title = "Next year is free", year = 2028))
        val q1 = Quarter(2027, 1)
        repeat(3) { store.save(Target(goalId = 1, title = "T$it", amount = 1.0, unit = "x", quarter = q1)) }
        assertFailsWith<RuleBroken> { store.save(Target(goalId = 1, title = "T4", amount = 1.0, unit = "x", quarter = q1)) }
        store.save(Target(goalId = 1, title = "T4", amount = 1.0, unit = "x", quarter = q1.next))
    }

    @Test
    fun `a rough day keeps two and moves the rest`() = runBlocking {
        signed(item("Case study", 9, 90, must = true), item("Read", 19, 45, must = true), item("Bill"), item("Clients"), item("Video", 16, 60).copy(moves = 3))
        assertEquals(3, store.shrink(tuesday, keep = 2, to = wednesday))
        assertEquals(listOf("Case study", "Read"), store.items(tuesday).first().filter { !it.state.answered }.map { it.title })
        val there = store.items(wednesday).first()
        assertEquals(setOf("Bill", "Clients", "Video"), there.map { it.title }.toSet())
        assertEquals(30, there.first { it.title == "Video" }.minutes, "moved three times before, so it is half the size now")
    }

    @Test
    fun `the next alert follows the plan`() = runBlocking {
        settings.update { it.copy(welcomed = true) }
        val (a) = signed(item("Write", 9, 90, must = true, level = Level.RELENTLESS), item("No time"))
        suspend fun next() = store.plan().next(now.local(), now::localAt)
        suspend fun rings() = next().map { it.ring.stage to it.ring.at }
        assertEquals(
            listOf(
                Stage.HEADS_UP to tuesday.atTime(8, 50),
                Stage.CLOSE_DAY to tuesday.atTime(21, 0),
                Stage.WAKE to wednesday.atTime(6, 0),
            ),
            rings(),
        )
        at(8, 50)
        store.log(next().first().ring.copy(at = now.time), "Write", now.ms())
        assertEquals(Stage.CALL to tuesday.atTime(9, 0), rings().first())
        at(9)
        store.putOff(a.id)
        assertEquals(Stage.CALL to tuesday.atTime(9, 10), rings().first())
        at(9, 10)
        store.start(a.id)
        assertEquals(Stage.TIME_UP to tuesday.atTime(10, 40), rings().first())
        val log = store.rings().first().single()
        assertEquals("10 min", log.answer)
    }

    @Test
    fun `everything survives a backup, and photos too`() = runBlocking {
        val goal = store.save(Goal(title = "24 books", why = "Because", year = 2027, voice = "v1.m4a"))
        File(Backups.voiceFolder(context).apply { mkdirs() }, "v1.m4a").writeText("voice")
        store.writeLetter(2027, "Rest first.", seal = true)
        store.save(com.clintdoesdev.resolve.planner.BigDay(title = "Exam", date = wednesday))
        val target = store.save(Target(goalId = goal, title = "Six books", amount = 6.0, unit = "books", quarter = Quarter(2027, 1)))
        store.save(Step(targetId = target, title = "Read", from = tuesday, start = LocalTime.of(19, 0)))
        val (a) = signed(item("Read", 19))
        File(Backups.photoFolder(context).apply { mkdirs() }, "p1.jpg").writeText("picture")
        store.done(a.id)
        store.keep(Proof(a.id, note = "Chapter 4", photo = "p1.jpg"))
        settings.update { it.copy(name = "Clinton", freeMinutes = 300) }

        val file = ByteArrayOutputStream().also { Backups(context, store).save(it) }.toByteArray()
        File(Backups.photoFolder(context), "p1.jpg").delete()
        File(Backups.voiceFolder(context), "v1.m4a").delete()
        settings.update { it.copy(name = "", freeMinutes = 360) }

        store.close(); open()
        val restored = Backups(context, store).restore(ByteArrayInputStream(file))
        assertEquals(1, restored.items)
        assertEquals("Read", store.items(tuesday).first().single().title)
        assertEquals("Chapter 4", store.proof(a.id).first()?.note)
        assertEquals("Six books", store.aims().first().single().target.title)
        assertEquals(LocalTime.of(19, 0), store.aims().first().single().steps.single().start)
        assertEquals("picture", File(Backups.photoFolder(context), "p1.jpg").readText())
        assertEquals("voice", File(Backups.voiceFolder(context), "v1.m4a").readText())
        assertEquals("Rest first.", store.year(2027).first().letter)
        assertEquals("Exam", store.bigDays().first().single().title)
        assertEquals("Clinton" to 300, settings.now.name to settings.now.freeMinutes)
        assertTrue(store.day(tuesday).first().closed)
    }

    @Test
    fun `a backup of the first version still opens`() = runBlocking {
        val old = """{"version":1,"savedAt":5,"settings":{"wake":360,"sleep":1350,"close":1260,"restDays":64,"freeMinutes":300,"theme":"DARK","sound":true,"vibrate":true,"name":"C","wakeAlarm":false,"plainAlarm":false},
            "goals":[{"id":1,"title":"Run","why":"","year":2027,"state":"ACTIVE"}],
            "steps":[{"id":1,"title":"Run 5 km","minutes":40,"days":42,"must":true,"level":"FIRM","proof":"NONE","counts":"EACH_TIME","fromDay":20000,"stopped":false}],
            "items":[{"id":3,"day":${tuesday.toEpochDay()},"title":"Run 5 km","minutes":40,"must":true,"level":"FIRM","state":"OPEN","moves":0,"laters":0,"pausedMs":0,"addedMinutes":0}]}"""
        val file = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { it.putNextEntry(ZipEntry("data.json")); it.write(old.toByteArray()); it.closeEntry() } }.toByteArray()
        assertEquals(1, Backups(context, store).restore(ByteArrayInputStream(file)).items)
        assertEquals("Run 5 km", store.items(tuesday).first().single().title)
        assertTrue(settings.now.eveningSave)
        assertEquals("Run", store.goals().first().single().title)
    }

    @Test
    fun `a bad file changes nothing`() = runBlocking<Unit> {
        store.add(item("Still here"))
        val backups = Backups(context, store)
        assertFailsWith<BadBackup> { backups.restore(ByteArrayInputStream("hello".toByteArray())) }
        val zip = { name: String, text: String ->
            ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { it.putNextEntry(ZipEntry(name)); it.write(text.toByteArray()); it.closeEntry() } }.toByteArray()
        }
        assertFailsWith<BadBackup> { backups.restore(ByteArrayInputStream(zip("data.json", "{ not json"))) }
        assertFailsWith<BadBackup> { backups.restore(ByteArrayInputStream(zip("photos/../../evil.txt", "x"))) }
        assertFalse(File(context.filesDir.parentFile, "evil.txt").exists())
        assertEquals("Still here", store.items(tuesday).first().single().title)
    }

    @Test
    fun `settings are there before the first unlock`() {
        settings.update { it.copy(hours = it.hours.copy(close = LocalTime.of(20, 30), restDays = setOf(java.time.DayOfWeek.SUNDAY))) }
        val again = SettingsStore(context)
        assertEquals(LocalTime.of(20, 30), again.now.hours.close)
        assertEquals(setOf(java.time.DayOfWeek.SUNDAY), again.now.hours.restDays)
        assertNotNull(again.flow.value)
    }

    private suspend fun planted(): Aim {
        val id = store.plant(
            Goal(title = "Half marathon", why = "For my health", year = 2027),
            Target(goalId = 0, title = "36 runs", amount = 36.0, unit = "runs", quarter = Quarter(2027, 1), start = LocalDate.of(2027, 1, 4), end = LocalDate.of(2027, 3, 28)),
            Step(title = "Run 5 km", minutes = 40, days = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY), from = LocalDate.of(2027, 1, 4)),
        )
        return store.aims().first().single { it.target.id == id }
    }

    @Test
    fun `a goal, its number and its first step go in together or not at all`() = runBlocking {
        val aim = planted()
        assertEquals("Half marathon", aim.goal.title)
        assertEquals("Run 5 km", aim.steps.single().title)

        repeat(2) { store.save(Target(goalId = aim.goal.id, title = "Other", amount = 1.0, unit = "things", quarter = Quarter(2027, 1))) }
        assertFailsWith<RuleBroken> { store.plant(Goal(title = "One too many", year = 2027), aim.target.copy(id = 0)) }
        assertEquals(1, store.goals().first().size, "the goal did not stay behind without its target")
    }

    @Test
    fun `picking a way out changes the plan`() = runBlocking {
        val aim = planted()
        store.addGain(aim.target.id, 10.0)
        val ways = store.aims().first().single().pace(tuesday).ways()
        store.take(aim.target.id, ways.filterIsInstance<Way.DoMore>().single())
        assertEquals(4, store.steps().first().single().days.size)

        store.take(aim.target.id, ways.filterIsInstance<Way.TakeLonger>().single())
        val later = store.aims().first().single().target
        assertTrue(later.end > LocalDate.of(2027, 3, 28))
        assertEquals(36.0, later.amount)
    }

    @Test
    fun `closing a quarter`() = runBlocking {
        val aim = planted()
        store.addGain(aim.target.id, 30.0)
        store.save(aim.steps.single().copy(id = 0, title = "Gym", stopped = true))
        now.time = LocalDate.of(2027, 3, 30).atTime(18, 0)
        store.closeQuarter(mapOf(aim.target.id to 6.0))
        // Asked again, there is nothing left to close.
        store.closeQuarter(mapOf(aim.target.id to 6.0))
        val all = store.aims().first()
        assertEquals(2, all.size)
        val old = all.single { it.target.id == aim.target.id }
        val new = all.single { it.target.id != aim.target.id }
        assertEquals(TargetState.ROLLED_OVER, old.target.state)
        assertEquals(6.0, new.target.amount)
        assertEquals("Six runs", new.target.title)
        assertEquals(Quarter(2027, 2), new.target.quarter)
        assertEquals(LocalDate.of(2027, 4, 1), new.target.start)
        assertEquals("Run 5 km", new.steps.single().title, "the habit goes on, and what was stopped stays stopped")
        assertEquals(30.0, old.done, "and the old quarter keeps its number")

        store.closeQuarter(mapOf(new.target.id to null))
        assertTrue(store.steps().first().all { it.stopped })
        val over = store.aims().first().single { it.target.id == new.target.id }
        assertEquals(TargetState.RELEASED, over.target.state)
        assertEquals(GoalState.RELEASED, over.goal.state)
        store.plant(over.goal, over.target.copy(id = 0, quarter = Quarter(2027, 3), state = TargetState.ACTIVE))
        assertEquals(GoalState.ACTIVE, store.goals().first().single().state)
    }

    @Test
    fun `a target that landed goes on with a new number, or into a plan that is there`() = runBlocking {
        val aim = planted()
        store.addGain(aim.target.id, 37.0)
        val q2 = store.plant(aim.goal, Target(goalId = 0, title = "20 runs", amount = 20.0, unit = "runs", quarter = Quarter(2027, 2)))
        now.time = LocalDate.of(2027, 3, 31).atTime(18, 0)
        store.closeQuarter(mapOf(aim.target.id to 45.0))
        val all = store.aims().first()
        assertEquals(TargetState.LANDED, all.single { it.target.id == aim.target.id }.target.state)
        val next = all.single { it.target.id == q2 }
        assertEquals("45 runs" to 45.0, next.target.title to next.target.amount)
        assertEquals("Run 5 km", next.steps.single().title)
        assertEquals(2, all.size)
    }

    @Test
    fun `planning a quarter changes the steps with the number`() = runBlocking {
        val aim = planted()
        val days = aim.steps.single().days
        store.planQuarter(mapOf(aim.target.id to aim.target.amount))
        assertEquals(days, store.steps().first().single().days)
        now.time = LocalDate.of(2027, 1, 2).atTime(9, 0)
        store.planQuarter(mapOf(aim.target.id to 65.0))
        val new = store.aims().first().single()
        assertEquals("65 runs", new.target.title)
        assertTrue(new.steps.single().days.size >= 5)
        assertTrue(new.steps.single().days.containsAll(days))
    }

    @Test
    fun `the last quarter rolls into a new year`() = runBlocking {
        val aim = planted()
        val q4 = store.plant(aim.goal, aim.target.copy(id = 0, quarter = Quarter(2027, 4), start = LocalDate.of(2027, 10, 1), end = LocalDate.of(2027, 12, 31)), stepsOf = aim.target.id)
        assertEquals(q4, store.steps().first().single().targetId, "the steps count for the new quarter now")
        now.time = LocalDate.of(2027, 12, 29).atTime(18, 0)
        store.closeQuarter(mapOf(q4 to 36.0))
        val new = store.aims().first().single { it.goal.year == 2028 }
        assertEquals("Half marathon", new.goal.title)
        assertEquals(Quarter(2028, 1), new.target.quarter)
        assertEquals(LocalDate.of(2028, 1, 1), new.target.start)
        assertEquals("Run 5 km", new.steps.single().title)
    }

    @Test
    fun `days in a row come from the days themselves`() = runBlocking {
        suspend fun close(day: LocalDate, title: String = "Read") {
            now.time = day.atTime(6, 0)
            store.sign(day, listOf(Item(day = day, title = title, start = LocalTime.of(9, 0), must = true)))
            store.done(store.items(day).first().single().id)
        }
        for (i in 0L..4L) close(tuesday.plusDays(i))
        val sunday = tuesday.plusDays(5)
        now.time = sunday.atTime(8, 0)
        val history = store.history(sunday).first()
        assertEquals(5, history.chain.now)
        assertEquals(5, history.total(tuesday, sunday).kept)
        // Nothing is signed on Sunday, so the chain is at risk tonight. With the switch off, or rest planned, it is not.
        settings.update { it.copy(welcomed = true) }
        assertEquals(5, store.plan().atRisk)
        assertTrue(store.plan().next(now.local(), now::localAt).any { it.ring.stage == Stage.SAVE })
        settings.update { it.copy(eveningSave = false) }
        assertEquals(0, store.plan().atRisk)
        settings.update { it.copy(eveningSave = true) }
        close(sunday); close(sunday.plusDays(1))
        // Seven days earn a spare link, and it would hold the chain.
        assertEquals(1, store.history(sunday.plusDays(1)).first().chain.spares)
        assertEquals(0, store.plan().atRisk)
        assertEquals(7, store.doneBetween(tuesday.atStartOfDay(), sunday.plusDays(1).atTime(23, 0)).first())
    }

    @Test
    fun `a letter is sealed once`() = runBlocking<Unit> {
        store.writeLetter(2027, "By now the race is run.")
        store.writeLetter(2027, "By now the race is run. Rest a week.")
        assertFalse(store.year(2027).first().sealed)
        assertFailsWith<RuleBroken> { store.writeLetter(2028, " ", seal = true) }
        store.writeLetter(2027, "By now the race is run. Rest a week.", seal = true)
        val note = store.year(2027).first()
        assertTrue(note.sealed)
        assertFalse(note.opensToday(LocalDate.of(2027, 12, 30)))
        assertTrue(note.opensToday(LocalDate.of(2027, 12, 31)))
        assertFailsWith<RuleBroken> { store.writeLetter(2027, "Something else") }
    }

    @Test
    fun `signing a year carries goals over and lets others go`() = runBlocking {
        val q4 = Quarter(2026, 4)
        now.time = LocalDate.of(2026, 12, 31).atTime(20, 0)
        val books = store.plant(Goal(title = "24 books", year = 2026), Target(goalId = 0, title = "Six books", amount = 6.0, unit = "books", quarter = q4), Step(title = "Read", from = q4.start))
        store.addGain(books, 4.0)
        val done = store.plant(Goal(title = "Run", year = 2026), Target(goalId = 0, title = "36 runs", amount = 36.0, unit = "runs", quarter = q4))
        store.addGain(done, 40.0)
        val video = store.plant(Goal(title = "50 videos", year = 2027), Target(goalId = 0, title = "13 videos", amount = 13.0, unit = "videos", quarter = Quarter(2027, 1)), Step(title = "Film", from = Quarter(2027, 1).start))
        val aims = store.aims().first()
        val ids = aims.associate { it.target.id to it.goal.id }
        store.signYear(2027, carry = listOf(ids.getValue(books), ids.getValue(done)), leave = listOf(ids.getValue(video)))
        val after = store.aims().first()
        assertTrue(store.year(2027).first().signed)
        val new = after.filter { it.goal.year == 2027 && it.goal.state == com.clintdoesdev.resolve.planner.GoalState.ACTIVE }
        assertEquals(listOf("24 books" to 2.0, "Run" to 36.0), new.map { it.goal.title to it.target.amount })
        assertEquals(LocalDate.of(2027, 1, 1), new.first().target.start)
        assertEquals("Read", new.first().steps.single().title)
        assertEquals(TargetState.ROLLED_OVER, after.single { it.target.id == books }.target.state)
        assertEquals(TargetState.LANDED, after.single { it.target.id == done }.target.state)
        assertTrue(after.single { it.target.id == video }.steps.single().stopped)
        // Signing again changes nothing: the goals are there already.
        store.signYear(2027, carry = listOf(ids.getValue(books)), leave = emptyList())
        assertEquals(2, store.goals().first().count { it.year == 2027 && it.state == com.clintdoesdev.resolve.planner.GoalState.ACTIVE })
    }

    @Test
    fun `work for a big day finds its own days`() = runBlocking {
        val id = store.save(com.clintdoesdev.resolve.planner.BigDay(title = "Networks exam", date = tuesday.plusDays(10), blocks = 4, minutes = 90))
        val days = store.prepare(id)
        assertEquals(4, days.size)
        assertEquals(4, store.prep().first().getValue(id).size)
        // Asked again, there is nothing to add. One that was dropped is planned again.
        assertEquals(emptyList(), store.prepare(id))
        store.drop(store.prep().first().getValue(id).first().id, Reason.FORGOT)
        assertEquals(1, store.prepare(id).size)
        store.deleteBigDay(id)
        assertTrue(store.bigDays().first().isEmpty())
        assertTrue(store.prep().first().isEmpty())
    }
}
