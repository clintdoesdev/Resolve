package com.novapixelstudios.resolve

import android.app.Notification
import android.app.NotificationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.novapixelstudios.resolve.alarm.RingService
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Level
import com.novapixelstudios.resolve.planner.Reason
import com.novapixelstudios.resolve.planner.Ring
import com.novapixelstudios.resolve.planner.Stage
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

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
    }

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

    @Test fun `something answered a moment ago does not ring`() {
        runBlocking { app.graph.store.done(study) }
        ring(study, Stage.FULL_ALARM)
        soon()
        assertNull(app.graph.alarms.ringing.value)
        assertEquals(emptyList(), notices.map { it.title })
    }
}
