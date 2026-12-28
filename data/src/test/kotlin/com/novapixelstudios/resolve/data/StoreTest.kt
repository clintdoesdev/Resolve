package com.novapixelstudios.resolve.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.novapixelstudios.resolve.planner.Counts
import com.novapixelstudios.resolve.planner.Goal
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Level
import com.novapixelstudios.resolve.planner.Proof
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Reason
import com.novapixelstudios.resolve.planner.RuleBroken
import com.novapixelstudios.resolve.planner.SOMEDAY
import com.novapixelstudios.resolve.planner.Stage
import com.novapixelstudios.resolve.planner.State
import com.novapixelstudios.resolve.planner.Step
import com.novapixelstudios.resolve.planner.Target
import com.novapixelstudios.resolve.planner.TargetState
import com.novapixelstudios.resolve.planner.Way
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
        val goal = store.save(Goal(title = "24 books", why = "Because", year = 2027))
        val target = store.save(Target(goalId = goal, title = "Six books", amount = 6.0, unit = "books", quarter = Quarter(2027, 1)))
        store.save(Step(targetId = target, title = "Read", from = tuesday, start = LocalTime.of(19, 0)))
        val (a) = signed(item("Read", 19))
        File(Backups.photoFolder(context).apply { mkdirs() }, "p1.jpg").writeText("picture")
        store.done(a.id)
        store.keep(Proof(a.id, note = "Chapter 4", photo = "p1.jpg"))
        settings.update { it.copy(name = "Clinton", freeMinutes = 300) }

        val file = ByteArrayOutputStream().also { Backups(context, store).save(it) }.toByteArray()
        File(Backups.photoFolder(context), "p1.jpg").delete()
        settings.update { it.copy(name = "", freeMinutes = 360) }

        store.close(); open()
        val restored = Backups(context, store).restore(ByteArrayInputStream(file))
        assertEquals(1, restored.items)
        assertEquals("Read", store.items(tuesday).first().single().title)
        assertEquals("Chapter 4", store.proof(a.id).first()?.note)
        assertEquals("Six books", store.aims().first().single().target.title)
        assertEquals(LocalTime.of(19, 0), store.aims().first().single().steps.single().start)
        assertEquals("picture", File(Backups.photoFolder(context), "p1.jpg").readText())
        assertEquals("Clinton" to 300, settings.now.name to settings.now.freeMinutes)
        assertTrue(store.day(tuesday).first().closed)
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
        now.time = LocalDate.of(2027, 3, 30).atTime(18, 0)
        val next = store.rollOver(aim.target.id)
        assertFailsWith<RuleBroken> { store.rollOver(aim.target.id) }
        val all = store.aims().first()
        val old = all.single { it.target.id == aim.target.id }
        val new = all.single { it.target.id == next }
        assertEquals(TargetState.ROLLED_OVER, old.target.state)
        assertEquals(6.0, new.target.amount)
        assertEquals("Six runs", new.target.title)
        assertEquals(Quarter(2027, 2), new.target.quarter)
        assertEquals("Run 5 km", new.steps.single().title, "the habit goes on")
        assertEquals(30.0, old.done, "and the old quarter keeps its number")

        store.close(next, TargetState.RELEASED)
        assertTrue(store.steps().first().single().stopped)
    }

    @Test
    fun `the last quarter rolls into a new year`() = runBlocking {
        val aim = planted()
        val q4 = store.plant(aim.goal, aim.target.copy(id = 0, quarter = Quarter(2027, 4), start = LocalDate.of(2027, 10, 1), end = LocalDate.of(2027, 12, 31)), stepsOf = aim.target.id)
        assertEquals(q4, store.steps().first().single().targetId, "the steps count for the new quarter now")
        now.time = LocalDate.of(2027, 12, 29).atTime(18, 0)
        val next = store.rollOver(q4)
        val new = store.aims().first().single { it.target.id == next }
        assertEquals(2028, new.goal.year)
        assertEquals("Half marathon", new.goal.title)
        assertEquals(Quarter(2028, 1), new.target.quarter)
    }
}
