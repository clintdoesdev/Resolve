package com.clintdoesdev.resolve.alarm

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.database.sqlite.SQLiteFullException
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import com.clintdoesdev.resolve.data.Backups
import com.clintdoesdev.resolve.data.Now
import com.clintdoesdev.resolve.data.PlanFile
import com.clintdoesdev.resolve.data.SettingsStore
import com.clintdoesdev.resolve.data.Store
import com.clintdoesdev.resolve.planner.Goal
import com.clintdoesdev.resolve.planner.Item
import com.clintdoesdev.resolve.planner.Ladder
import com.clintdoesdev.resolve.planner.Level
import com.clintdoesdev.resolve.planner.Part
import com.clintdoesdev.resolve.planner.Quarter
import com.clintdoesdev.resolve.planner.Ring
import com.clintdoesdev.resolve.planner.Stage
import com.clintdoesdev.resolve.planner.State
import com.clintdoesdev.resolve.planner.Step
import com.clintdoesdev.resolve.planner.Stop
import com.clintdoesdev.resolve.planner.Target
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

private class FakeNow(var time: LocalDateTime) : Now() {
    override fun ms(): Long = time.toInstant(ZoneOffset.UTC).toEpochMilli()
    override fun zone(): ZoneId = ZoneOffset.UTC
}

private class TestDoors(private val context: Context) : Doors {
    private fun to(name: String) = Intent(context, Application::class.java).setAction(name)
    override fun alarm(ring: Ring) = Alarms.with(to("alarm"), ring)
    override fun answer(itemId: Long) = to("answer")
    override fun focus(itemId: Long) = to("focus")
    override fun closeDay(date: LocalDate) = to("close")
    override fun sign() = to("sign")
    override fun today() = to("today")
}

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class AlarmsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val tuesday = LocalDate.of(2027, 2, 9)
    private val now = FakeNow(tuesday.atTime(6, 0))
    private val settings = SettingsStore(context)
    private val store = Store.inMemory(context, settings, now)
    private var databaseUsed = false
    private var full = false
    private var soundForbidden = false
    private lateinit var alarms: Alarms
    private val manager = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val notices = shadowOf(context.getSystemService(NotificationManager::class.java))

    @Before
    fun set() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val phone = object : ContextWrapper(context) {
            override fun startForegroundService(service: Intent): ComponentName? = if (soundForbidden) error("Not allowed from the background") else super.startForegroundService(service)
        }
        alarms = Alarms(phone, settings, PlanFile(context, now), now, TestDoors(context)) { databaseUsed = true; if (full) throw SQLiteFullException() else store }
        store.changed = { alarms.sync() }
    }

    @After
    fun close() = store.close()

    private fun at(h: Int, m: Int = 0) { now.time = tuesday.atTime(h, m) }

    /** What Android was asked to do: the stage and time of every alarm that is set. */
    private fun waiting(): List<Pair<Stage, LocalTime>> = manager.scheduledAlarms.map { alarm ->
        val ring = Alarms.ringOf(shadowOf(alarm.operation).savedIntent)!!
        assertEquals(now.msAt(ring.at), alarm.triggerAtMs, "the alarm is set for the moment it is about")
        ring.stage to ring.at.toLocalTime()
    }.sortedBy { it.second }

    /** The alarm that is due now goes off. */
    private suspend fun ring() = alarms.rang(Alarms.ringOf(shadowOf(manager.scheduledAlarms.first { it.triggerAtMs == now.ms() }.operation).savedIntent)!!)

    private fun unlocked(yes: Boolean) = shadowOf(context.getSystemService(UserManager::class.java)).setUserUnlocked(yes)

    private suspend fun day(vararg items: Item): List<Item> {
        store.sign(tuesday, items.toList(), acceptTooMuch = true)
        return store.items(tuesday).first()
    }

    private val study = Item(day = tuesday, title = "Write case study 3", start = LocalTime.of(9, 0), minutes = 90, must = true, level = Level.RELENTLESS)

    @Test
    fun `only the next step of each item is set`() = runBlocking<Unit> {
        day(study, Item(day = tuesday, title = "Read", start = LocalTime.of(19, 0), level = Level.QUIET))
        assertEquals(listOf(Stage.HEADS_UP to LocalTime.of(8, 50), Stage.CALL to LocalTime.of(19, 0), Stage.CLOSE_DAY to LocalTime.of(21, 0)), waiting())
    }

    @Test
    fun `calls use the alarm clock, which Android never holds back`() = runBlocking<Unit> {
        day(study.copy(level = Level.QUIET))
        val call = manager.scheduledAlarms.first { it.triggerAtMs == now.msAt(tuesday.atTime(9, 0)) }
        assertNotNull(call.alarmClockInfo)
    }

    @Test
    fun `without the permission it still rings, as close as Android allows`() = runBlocking<Unit> {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        day(study.copy(level = Level.QUIET))
        assertEquals(Stage.CALL to LocalTime.of(9, 0), waiting().first())
        assertNull(manager.scheduledAlarms.first().alarmClockInfo)
    }

    @Test
    fun `each ring sets the one after it, and an answer clears them all`() = runBlocking<Unit> {
        val (item) = day(study)
        for ((h, m, next) in listOf(Triple(8, 50, Stage.CALL), Triple(9, 0, Stage.CALL_AGAIN), Triple(9, 3, Stage.FULL_ALARM))) {
            at(h, m)
            ring()
            assertEquals(next, waiting().first().first)
        }
        assertEquals(3, store.rings().first().size, "every ring is in the log")
        at(9, 4)
        alarms.start(item.id)
        assertEquals(listOf(Stage.TIME_UP to LocalTime.of(10, 34), Stage.CLOSE_DAY to LocalTime.of(21, 0)), waiting())
        assertEquals(State.RUNNING, store.item(item.id).first()?.state)
        assertTrue(store.rings().first().all { it.answer == "Start" })
        at(10, 30)
        alarms.done(item.id)
        assertTrue(waiting().isEmpty(), "the day closed itself")
    }

    @Test
    fun `ten more minutes moves the calls, and works twice`() = runBlocking<Unit> {
        val (item) = day(study)
        at(9)
        assertNotNull(alarms.later(item.id))
        assertEquals(Stage.CALL to LocalTime.of(9, 10), waiting().first())
        at(9, 10)
        assertNotNull(alarms.later(item.id))
        at(9, 20)
        assertNull(alarms.later(item.id))
        assertEquals(State.OPEN, store.item(item.id).first()?.state)
    }

    @Test
    fun `moving a time moves its alarm`() = runBlocking<Unit> {
        val (item) = day(study.copy(level = Level.QUIET))
        store.edit(item.copy(start = LocalTime.of(11, 30)))
        assertEquals(Stage.CALL to LocalTime.of(11, 30), waiting().first())
        assertEquals(2, waiting().size, "the old one is gone")
    }

    @Test
    fun `after a restart it rings from the saved plan, before anyone has unlocked the phone`() = runBlocking<Unit> {
        val (item) = day(study)
        // A restart: Android has dropped every alarm, and the database is still closed.
        manager.scheduledAlarms.toList().forEach { context.getSystemService(AlarmManager::class.java).cancel(it.operation!!) }
        unlocked(false)
        databaseUsed = false
        at(8, 55)
        alarms.sync()
        assertEquals(Stage.CALL to LocalTime.of(9, 0), waiting().first())
        at(9)
        ring()
        assertEquals(Stage.CALL_AGAIN to LocalTime.of(9, 3), waiting().first())
        at(9, 1)
        assertNotNull(alarms.start(item.id), "Start works on the lock screen")
        assertEquals(Stage.TIME_UP to LocalTime.of(10, 31), waiting().first())
        assertEquals(false, databaseUsed)

        // The first unlock: what happened is written down, with the times it happened at.
        unlocked(true)
        at(9, 20)
        alarms.sync()
        val running = store.item(item.id).first()!!
        assertEquals(State.RUNNING, running.state)
        assertEquals(now.msAt(tuesday.atTime(9, 1)), running.startedAt)
        assertEquals(listOf("CALL"), store.rings().first().map { it.stage })
    }

    @Test
    fun `two alarms in the same minute are both written down before the first unlock`() = runBlocking<Unit> {
        repeat(20) { round ->
            unlocked(true)
            now.time = tuesday.plusDays(round.toLong()).atTime(6, 0)
            val date = now.today()
            store.sign(date, listOf(study.copy(day = date), study.copy(day = date, title = "Call landlord", must = false)), acceptTooMuch = true)
            unlocked(false)
            now.time = date.atTime(9, 0)
            store.items(date).first().map { async(Dispatchers.Default) { alarms.rang(Ring(it.id, Stage.CALL, now.time)) } }.awaitAll()
            assertEquals(2, alarms.saved().log.size, "round $round")
            assertEquals(List(2) { Stage.CALL_AGAIN to LocalTime.of(9, 3) }, waiting().take(2), "round $round")
            unlocked(true)
            alarms.sync()
            assertEquals(emptyList(), alarms.saved().log, "it is all in the database now")
        }
        assertEquals(40, store.rings().first().size)
    }

    @Test
    fun `a phone that is full still rings, and goes on to the next call`() = runBlocking<Unit> {
        val (item) = day(study)
        full = true
        for ((h, m, next) in listOf(Triple(8, 50, 0), Triple(9, 0, 3), Triple(9, 3, 6))) {
            at(h, m)
            ring()
            assertNotNull(shadowOf(context).nextStartedService, "it rings")
            assertEquals(LocalTime.of(9, next), waiting().first().second, "and not again at once")
        }
        assertNull(alarms.start(item.id), "nothing can be saved, and nothing breaks")
        full = false
        assertEquals(State.RUNNING, alarms.start(item.id)?.state)
    }

    @Test
    fun `an answer from before the first unlock waits until the database takes it`() = runBlocking<Unit> {
        val (item) = day(study)
        unlocked(false)
        at(9, 1)
        alarms.start(item.id)
        unlocked(true)
        full = true
        alarms.sync()
        assertEquals(Stage.TIME_UP to LocalTime.of(10, 31), waiting().first(), "the timer goes on")
        assertEquals(State.OPEN, store.item(item.id).first()?.state)
        full = false
        alarms.sync()
        assertEquals(now.msAt(tuesday.atTime(9, 1)), store.item(item.id).first()?.startedAt)
    }

    @Test
    fun `a phone that forbids the sound still shows the alarm, and it can ring from its page`() = runBlocking<Unit> {
        day(study)
        soundForbidden = true
        for ((h, m) in listOf(8 to 50, 9 to 0, 9 to 3, 9 to 6)) {
            at(h, m)
            ring()
        }
        assertNotNull(notices.allNotifications.single().fullScreenIntent)
        assertEquals(Stage.FULL_ALARM to LocalTime.of(9, 13), waiting().first(), "the next round comes")
        assertNull(shadowOf(context).nextStartedService)
        soundForbidden = false
        alarms.soundHere(Ring(1, Stage.FULL_ALARM, now.time))
        assertNotNull(shadowOf(context).nextStartedService)
    }

    @Test
    fun `a phone that was off at the start time rings as soon as it is back`() = runBlocking<Unit> {
        day(study)
        at(9, 40)
        alarms.sync()
        val (stage, time) = waiting().first()
        assertEquals(Stage.CALL to LocalTime.of(9, 40), stage to time)
    }

    @Test
    fun `a call offers three answers, and a full alarm takes the screen`() = runBlocking<Unit> {
        val (item) = day(study)
        val saved = alarms.saved()
        at(9)
        alarms.notices.show(Ring(item.id, Stage.CALL, now.time), saved)
        val call = notices.allNotifications.single()
        assertEquals(listOf("Start", "10 min", "Can’t"), call.actions.map { it.title.toString() })
        assertEquals("1 h 30 min, starts now", call.extras.getCharSequence("android.text").toString())
        assertEquals("Rings again at 09:03", call.extras.getCharSequence("android.subText").toString())
        assertNull(call.fullScreenIntent)
        at(9, 6)
        alarms.notices.show(Ring(item.id, Stage.FULL_ALARM, now.time), saved)
        val alarm = notices.allNotifications.single()
        assertNotNull(alarm.fullScreenIntent)
        assertEquals("6 minutes late. Due 09:00", alarm.extras.getCharSequence("android.text").toString())
        alarms.start(item.id)
        assertEquals(1, notices.allNotifications.size, "the call is gone and the timer is there")
        assertTrue(notices.allNotifications.single().extras.getBoolean("android.showChronometer"))
    }

    @Test
    fun `an alarm with a tougher stop is not ended from its notification`() = runBlocking<Unit> {
        val (item) = day(study.copy(stop = Stop.STEPS))
        val saved = alarms.saved()
        fun start(stage: Stage) = shadowOf(alarms.notices.of(Ring(item.id, stage, now.time), saved)!!.third.actions.first { it.title == "Start" }.actionIntent)
        at(9)
        assertTrue(start(Stage.CALL).isBroadcast, "a call is started right there")
        at(9, 6)
        assertTrue(start(Stage.FULL_ALARM).isActivity)
        assertEquals("alarm", start(Stage.FULL_ALARM).savedIntent.action)
    }

    @Test
    fun `a routine says when the next part begins, and only the last one ends it`() = runBlocking<Unit> {
        val parts = listOf(Part("Water and stretch", 5), Part("Read ten pages", 10), Part("Shower", 5))
        val (item) = day(Item(day = tuesday, title = "Morning", start = LocalTime.of(9, 0), minutes = 20, parts = parts))
        fun due() = waiting().filter { it.first != Stage.CLOSE_DAY }
        fun shown() = notices.allNotifications.single()
        at(9)
        alarms.start(item.id)
        assertEquals(listOf(Stage.NEXT_PART to LocalTime.of(9, 5), Stage.TIME_UP to LocalTime.of(9, 20)), due())
        assertEquals("Water and stretch", shown().extras.getCharSequence("android.title").toString())
        assertEquals(listOf("Next", "Pause"), shown().actions.map { it.title.toString() })
        at(9, 5)
        ring()
        assertEquals("Read ten pages", shown().extras.getCharSequence("android.title").toString())
        assertEquals(listOf(Stage.NEXT_PART to LocalTime.of(9, 15), Stage.TIME_UP to LocalTime.of(9, 20)), due())
        // Three minutes were enough this time, so everything after it comes earlier.
        at(9, 8)
        alarms.nextPart(item.id)
        assertEquals("Shower", shown().extras.getCharSequence("android.title").toString())
        assertEquals("Done", shown().actions.first().title.toString())
        assertEquals(listOf(Stage.TIME_UP to LocalTime.of(9, 13)), due())
    }

    @Test
    fun `the last round of an alarm has the voice of its owner`() = runBlocking<Unit> {
        val file = java.io.File(Backups.voiceFolder(context).apply { mkdirs() }, "why.m4a").apply { writeText("voice") }
        val target = store.plant(
            Goal(title = "New portfolio", year = 2027, voice = file.name),
            Target(goalId = 0, title = "Four", amount = 4.0, unit = "case studies", quarter = Quarter(2027, 1), start = tuesday, end = LocalDate.of(2027, 3, 31)),
            Step(title = "Case study", days = setOf(tuesday.dayOfWeek), from = tuesday),
        )
        val step = store.steps().first().single { it.targetId == target }
        val (item) = day(study.copy(stepId = step.id))
        fun voice(round: Int, stage: Stage = Stage.FULL_ALARM) = alarms.voiceFor(Ring(item.id, stage, now.time, round = round), alarms.saved())
        assertEquals(file, voice(Ladder.ROUNDS))
        assertNull(voice(1), "the first rounds are the alarm alone")
        assertNull(voice(Ladder.ROUNDS, Stage.CALL_AGAIN))
        // It is personal, so it stays behind the lock until the phone was unlocked once.
        unlocked(false)
        assertNull(voice(Ladder.ROUNDS))
        unlocked(true)
        file.delete()
        assertNull(voice(Ladder.ROUNDS))
    }

    @Test
    fun `a later time ends the calls and the timer, and calls again then`() = runBlocking<Unit> {
        val (item) = day(study)
        at(8, 50)
        ring()
        at(9)
        ring()
        val saved = { alarms.saved() }
        val call = Ring(item.id, Stage.CALL, now.time)
        assertEquals(false, alarms.isSettled(call, saved()))
        store.edit(item.copy(start = LocalTime.of(20, 0)))
        assertTrue(alarms.isSettled(call, saved()), "it is quiet until then")
        assertTrue(notices.activeNotifications.none { it.tag == "item" })
        assertTrue(Stage.HEADS_UP to LocalTime.of(19, 50) in waiting())
        // The same for something that runs: no timer is left on the lock screen.
        store.start(item.id)
        assertTrue(notices.activeNotifications.any { it.tag == "timer" })
        store.edit(store.item(item.id).first()!!.copy(start = LocalTime.of(21, 0)))
        assertTrue(notices.activeNotifications.none { it.tag == "timer" })
        assertTrue(Stage.HEADS_UP to LocalTime.of(20, 50) in waiting())
    }

    @Test
    fun `Android may not hold an alarm back`() = runBlocking<Unit> {
        val (item) = day(study)
        val rings = listOf(Stage.HEADS_UP, Stage.CALL, Stage.FULL_ALARM, Stage.TIME_UP).map { Ring(item.id, it, now.time) } + listOf(Stage.WAKE, Stage.TEST, Stage.CLOSE_DAY).map { Ring(null, it, now.time) }
        // Android asks the notification itself. The question is not public, so it is asked by name.
        val atOnce = Notification::class.java.getMethod("shouldShowForegroundImmediately")
        for (ring in rings) assertEquals(true, atOnce.invoke(alarms.notices.of(ring, alarms.saved())!!.third), "${ring.stage}")
    }

    @Test
    fun `the wake-up alarm comes back until someone is up`() = runBlocking<Unit> {
        settings.update { it.copy(wakeAlarm = true, welcomed = true) }
        at(0, 20)
        day(study)
        fun wake() = manager.scheduledAlarms.map { Alarms.ringOf(shadowOf(it.operation).savedIntent)!! }.single { it.stage == Stage.WAKE }.at
        assertEquals(tuesday.atTime(6, 0), wake(), "the day is signed, and still has to begin")
        alarms.awake()
        assertEquals(tuesday.atTime(6, 0), wake(), "a look at the phone at night changes nothing")
        at(6)
        ring()
        assertEquals(tuesday.atTime(6, 7), wake())
        assertTrue(notices.activeNotifications.isNotEmpty() || alarms.ringing.value != null || shadowOf(context).peekNextStartedService() != null)
        // Also before the first unlock.
        unlocked(false)
        alarms.awake()
        assertEquals(tuesday.plusDays(1).atTime(6, 0), wake())
        assertEquals(tuesday, PlanFile(context, now).read().plan.up)
    }

    @Test
    fun `channels have no sound of their own`() {
        val channels = context.getSystemService(NotificationManager::class.java).notificationChannels
        assertEquals(4, channels.size)
        assertTrue(channels.all { it.sound == null })
    }

    @Test
    fun `the overnight test only writes in the log`() = runBlocking<Unit> {
        at(22)
        val last = alarms.testNight(count = 20)
        assertTrue(last < tuesday.plusDays(1).atTime(6, 0))
        assertEquals(20, alarms.nightTests().size)
        val first = alarms.nightTests().first()
        now.time = first.plusSeconds(2)
        alarms.rang(Ring(null, Stage.TEST, first, loud = false))
        val row = store.rings().first().single()
        assertEquals(2000, row.rang - row.due)
        assertTrue(notices.allNotifications.isEmpty())
        assertEquals(19, alarms.nightTests().size)
    }

    @Test
    @Config(sdk = [33])
    fun `it works on Android 13 as well`() = runBlocking<Unit> {
        val (item) = day(study)
        assertEquals(Stage.HEADS_UP, waiting().first().first)
        alarms.start(item.id)
        assertEquals(Stage.TIME_UP, waiting().first().first)
    }

    @Test
    fun `a chain that would end tonight gets one word before closing time`() = runBlocking<Unit> {
        settings.update { it.copy(welcomed = true) }
        for (i in 4L downTo 1L) {
            val d = tuesday.minusDays(i)
            now.time = d.atTime(8, 0)
            store.sign(d, listOf(Item(day = d, title = "Read")))
            store.done(store.items(d).first().single().id)
        }
        at(7)
        val (read) = day(Item(day = tuesday, title = "Read"), Item(day = tuesday, title = "Pay the bill"))
        assertTrue(Stage.SAVE to LocalTime.of(20, 30) in waiting())
        at(20, 30)
        soundForbidden = true
        ring()
        fun shown() = notices.allNotifications.filter { it.extras.getString("android.title") == "4 days end at midnight" }
        val notice = shown().single()
        assertEquals("Two things left to answer", notice.extras.getString("android.text"))
        assertEquals(listOf("Close the day", "At 21:00"), notice.actions.map { it.title.toString() })
        // Once is enough: what comes next is closing time.
        assertEquals(listOf(Stage.CLOSE_DAY), waiting().map { it.first }.filter { it == Stage.SAVE || it == Stage.CLOSE_DAY })
        // When everything has its answer, it is gone.
        store.items(tuesday).first().forEach { store.done(it.id) }
        assertTrue(shown().isEmpty())
        assertTrue(read.id > 0)
    }
}
