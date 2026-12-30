package com.novapixelstudios.resolve

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import com.novapixelstudios.resolve.alarm.RingService
import com.novapixelstudios.resolve.data.Backups
import com.novapixelstudios.resolve.planner.Goal
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Ladder
import com.novapixelstudios.resolve.planner.Level
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.planner.Reason
import com.novapixelstudios.resolve.planner.Ring
import com.novapixelstudios.resolve.planner.Stage
import com.novapixelstudios.resolve.planner.State
import com.novapixelstudios.resolve.planner.Step
import com.novapixelstudios.resolve.planner.Target
import com.novapixelstudios.resolve.widgets.Widgets
import java.io.File
import java.time.Duration
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAppWidgetManager
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowService
import org.robolectric.shadows.util.DataSource

/** Before the first unlock Android answers a question about widgets with an error, and so does this one. */
@Implements(AppWidgetManager::class)
class NoHomeScreenYet : ShadowAppWidgetManager() {
    @Implementation
    override fun getAppWidgetIds(provider: ComponentName): IntArray {
        check(ApplicationProvider.getApplicationContext<TestApp>().graph.unlocked) { "User 0 must be unlocked for widgets to be available" }
        return super.getAppWidgetIds(provider)
    }
}

/** Android 9 to 13 while battery use is set to Restricted: a service that wants to hold on is ignored, and not told about it. */
@Implements(Service::class)
class DeafAndroid : ShadowService() {
    @Implementation
    public override fun startForeground(id: Int, notification: Notification) { if (listens) super.startForeground(id, notification) }
    @Implementation
    public override fun startForeground(id: Int, notification: Notification, foregroundServiceType: Int) { if (listens) super.startForeground(id, notification, foregroundServiceType) }

    companion object { var listens = false }
}

/** The service that rings, with everything it leaves in the list of notifications. */
@RunWith(RobolectricTestRunner::class)
class RingServiceTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val today = Seed.today
    private val service = Robolectric.buildService(RingService::class.java).create()
    private val notices get() = app.getSystemService(NotificationManager::class.java).activeNotifications.map { it.notification }.filter { Notification.FLAG_GROUP_SUMMARY and it.flags == 0 }
    private val Notification.title get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private var study = 0L
    private var call = 0L

    @Before fun aSignedDay() = runBlocking<Unit> {
        app.graph.settings.update { it.copy(welcomed = true) }
        app.now.time = today.atTime(6, 0)
        app.graph.store.sign(
            today,
            listOf(
                Item(day = today, title = "Write case study 3", start = LocalTime.of(9, 0), minutes = 90, must = true, level = Level.RELENTLESS),
                Item(day = today, title = "Call landlord", start = LocalTime.of(9, 6), minutes = 15),
            ),
        )
        study = app.graph.store.items(today).first().single { it.must }.id
        call = app.graph.store.items(today).first().single { !it.must }.id
        app.now.time = today.atTime(9, 6)
        holds(true)
    }

    /** What Android says about the service: whether it is in the foreground. */
    private fun holds(yes: Boolean) = shadowOf(app.getSystemService(ActivityManager::class.java)).setServices(
        listOf(ActivityManager.RunningServiceInfo().apply { service = ComponentName(app, RingService::class.java); foreground = yes }),
    )

    @After fun quiet() { service.destroy() }

    private fun ring(item: Long, stage: Stage) { service.get().onStartCommand(RingService.intent(app, Ring(item, stage, app.now.time)), 0, 1) }

    /** The service hears about an answer on the main thread. */
    private fun soon() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun `there is one notification while it rings`() {
        ring(study, Stage.CALL_AGAIN)
        app.graph.alarms.silence()
        soon()
        ring(study, Stage.FULL_ALARM)
        assertEquals(listOf("Write case study 3"), notices.map { it.title })
        assertNotNull(notices.single().fullScreenIntent)
    }

    @Test fun `when the sound is over it stays, and does not take the screen again`() {
        ring(study, Stage.FULL_ALARM)
        app.graph.alarms.silence()
        soon()
        assertEquals("Write case study 3", notices.single().title)
        assertNull(notices.single().fullScreenIntent)
    }

    @Test fun `any answer in the app ends it, and nothing is left behind`() {
        val answers = listOf<suspend () -> Unit>(
            { app.graph.store.done(study) },
            { app.graph.store.undo(study); ring(study, Stage.FULL_ALARM); app.graph.store.drop(study, Reason.TOO_TIRED) },
            { app.graph.store.undo(study); ring(study, Stage.FULL_ALARM); app.graph.store.move(study, today.plusDays(1), Reason.OUT_OF_TIME) },
        )
        ring(study, Stage.FULL_ALARM)
        for (answer in answers) {
            runBlocking { answer() }
            soon()
            assertNull(app.graph.alarms.ringing.value)
            assertEquals(emptyList(), notices.map { it.title })
        }
    }

    @Test fun `starting it leaves only the timer`() {
        ring(study, Stage.FULL_ALARM)
        runBlocking { app.graph.alarms.start(study) }
        soon()
        assertTrue(notices.single().extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
    }

    @Test fun `a call does not take the place of a full alarm`() {
        ring(study, Stage.FULL_ALARM)
        ring(call, Stage.CALL)
        assertEquals(setOf("Write case study 3", "Call landlord"), notices.map { it.title }.toSet())
        assertNotNull(notices.single { it.title == "Write case study 3" }.fullScreenIntent)
        assertEquals(study, app.graph.alarms.ringing.value?.ring?.itemId)
    }

    @Test
    @Config(shadows = [NoHomeScreenYet::class])
    fun `after a restart it rings and can be started before the first unlock`() {
        val users = shadowOf(app.getSystemService(UserManager::class.java))
        users.setUserUnlocked(false)
        app.onCreate()
        ring(study, Stage.FULL_ALARM)
        assertEquals("Write case study 3", notices.single().title)
        runBlocking {
            Widgets.refresh(app)
            app.graph.alarms.start(study)
        }
        soon()
        assertTrue(notices.single().extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertEquals(State.OPEN, runBlocking { app.graph.store.item(study).first() }?.state)

        // The PIN is given, and the database hears what happened.
        users.setUserUnlocked(true)
        app.sendBroadcast(Intent(Intent.ACTION_USER_UNLOCKED))
        soon()
        runBlocking { withTimeout(5000) { app.graph.store.item(study).first { it?.state == State.RUNNING } } }
    }

    @Test fun `the page of an alarm rings only when nothing else does`() {
        val page = AppDoors(app).alarm(Ring(study, Stage.FULL_ALARM, app.now.time))
        fun open() = Robolectric.buildActivity(AlarmActivity::class.java, page).use { it.create() }
        ring(call, Stage.CALL)
        open()
        assertNull(shadowOf(app).nextStartedService)
        app.graph.alarms.silence()
        soon()
        open()
        val started = shadowOf(app).nextStartedService
        assertEquals(RingService::class.java.name, started.component?.className)
        service.get().onStartCommand(started, 0, 1)
        assertNull(notices.single { it.title == "Write case study 3" }.fullScreenIntent, "its page is open already")
        app.graph.alarms.silence()
        soon()
        open()
        assertNull(shadowOf(app).nextStartedService, "it was silenced, so it stays quiet")
    }

    @Test fun `an alarm that has gone quiet can be opened without ringing again`() {
        val page = AppDoors(app).alarm(Ring(study, Stage.FULL_ALARM, app.now.time.minusMinutes(3)))
        Robolectric.buildActivity(AlarmActivity::class.java, page).use { it.create() }
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun `in the last round the owner speaks between the rings`() {
        val file = File(Backups.voiceFolder(app).apply { mkdirs() }, "why.m4a").apply { writeText("voice") }
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(file.path), ShadowMediaPlayer.MediaInfo(15_000, 0))
        runBlocking {
            val store = app.graph.store
            val target = store.plant(
                Goal(title = "New portfolio", year = 2027, voice = file.name),
                Target(goalId = 0, title = "Four", amount = 4.0, unit = "case studies", quarter = Quarter(2027, 1), start = today, end = today.plusDays(40)),
                Step(title = "Case study", days = setOf(today.dayOfWeek), from = today),
            )
            store.edit(store.item(study).first()!!.copy(stepId = store.steps().first().single { it.targetId == target }.id))
        }
        fun wait(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        fun now() = app.graph.alarms.ringing.value!!.let { it.count to it.speaks }
        service.get().onStartCommand(RingService.intent(app, Ring(study, Stage.FULL_ALARM, app.now.time, round = Ladder.ROUNDS)), 0, 1)
        assertEquals(0 to false, now())
        wait(Ladder.RING_MS + 700)
        assertEquals(0 to true, now())
        // It is longer than the usual rest, and nothing cuts it off.
        wait(Ladder.REST_MS + 2000)
        assertEquals(0 to true, now())
        wait(4000)
        assertEquals(1 to false, now())
    }

    @Test
    @Config(shadows = [DeafAndroid::class])
    fun `with battery use restricted, the alarm still opens its page, and only once`() {
        val alarm = Ring(study, Stage.FULL_ALARM, app.now.time)
        DeafAndroid.listens = false
        holds(false)
        ring(study, Stage.FULL_ALARM)
        assertEquals("Write case study 3", notices.single().title)
        assertNotNull(notices.single().fullScreenIntent)
        assertFalse(app.graph.alarms.soundHere(alarm), "the page is open, but Android has not seen it yet")

        // Now it has. A notification that could open the page a second time must not be left.
        DeafAndroid.listens = true
        holds(true)
        assertTrue(app.graph.alarms.soundHere(alarm))
        assertNull(notices.single().fullScreenIntent)
        app.graph.alarms.silence()
        soon()
        assertNull(notices.single().fullScreenIntent)
    }

    @Test fun `when Android ends the sound early, the item stays in the list`() {
        val other = Robolectric.buildService(RingService::class.java).create()
        other.get().onStartCommand(RingService.intent(app, Ring(study, Stage.FULL_ALARM, app.now.time)), 0, 1)
        other.destroy()
        assertNull(app.graph.alarms.ringing.value)
        assertEquals("Write case study 3", notices.single().title)
        assertNull(notices.single().fullScreenIntent)
    }

    @Test fun `something answered a moment ago does not ring`() {
        runBlocking { app.graph.store.done(study) }
        ring(study, Stage.FULL_ALARM)
        soon()
        assertNull(app.graph.alarms.ringing.value)
        assertEquals(emptyList(), notices.map { it.title })
    }
}
