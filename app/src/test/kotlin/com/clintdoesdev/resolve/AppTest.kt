package com.clintdoesdev.resolve

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.clintdoesdev.resolve.data.Backups
import com.clintdoesdev.resolve.guide.Guide
import com.clintdoesdev.resolve.planner.Goal
import com.clintdoesdev.resolve.planner.Item
import com.clintdoesdev.resolve.planner.Level
import com.clintdoesdev.resolve.planner.Part
import com.clintdoesdev.resolve.planner.Quarter
import com.clintdoesdev.resolve.planner.Ring
import com.clintdoesdev.resolve.planner.Stage
import com.clintdoesdev.resolve.planner.State
import com.clintdoesdev.resolve.planner.Step
import com.clintdoesdev.resolve.planner.Stop
import com.clintdoesdev.resolve.planner.Target
import com.clintdoesdev.resolve.planner.TargetState
import com.clintdoesdev.resolve.ui.MAIL
import com.clintdoesdev.resolve.ui.MAKER
import com.clintdoesdev.resolve.ui.PORTFOLIO
import java.io.File
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

/** Uses the app the way a person does: what can be read is read, and what can be pressed is pressed. */
@RunWith(RobolectricTestRunner::class)
class AppTest {
    // The newer rule never starts the app here: it waits for a frame, and the start screen waits for the app.
    @Suppress("DEPRECATION")
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val store get() = app.graph.store
    private val today = Seed.today

    // ---- hands and eyes

    private fun <T> now(block: suspend () -> T): T = runBlocking { block() }
    private fun open(route: Route, use: () -> Unit) = ActivityScenario.launch<MainActivity>(AppDoors(app).to(route)).use { settle(); use() }

    /** For pages on which something always moves. */
    private fun alive(route: Route, use: () -> Unit) = ActivityScenario.launch<MainActivity>(AppDoors(app).to(route)).use { pass(1500); use() }

    private fun settle(times: Int = 14) {
        rule.mainClock.autoAdvance = true
        repeat(times) { Thread.sleep(15); rule.mainClock.advanceTimeBy(100); rule.waitForIdle() }
    }

    /** For the welcome and the alarm, where the glass never rests. */
    private fun pass(ms: Long) {
        rule.mainClock.autoAdvance = false
        repeat((ms / 50).toInt()) { rule.mainClock.advanceTimeBy(50); Thread.sleep(3); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
    }

    /** The database answers in its own time, and a busy machine is slow: this looks again for a while before it gives up. */
    private fun <T> soon(look: () -> T): T {
        val end = System.nanoTime() + 25_000_000_000
        while (true) {
            try {
                return look()
            } catch (e: Throwable) {
                if (System.nanoTime() > end) throw e
                if (rule.mainClock.autoAdvance) settle(2) else pass(100)
            }
        }
    }

    private fun words() = rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().map { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } }
    private fun count(text: String) = rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().size
    private fun sees(text: String) = soon { assertTrue(count(text) > 0, "“$text” is not on the screen. This is: ${words()}") }
    private fun seesLabel(label: String) = soon { assertTrue(rule.onAllNodes(hasContentDescription(label, substring = true)).fetchSemanticsNodes().isNotEmpty(), "Nothing is called “$label”") }
    private fun missing(text: String) = soon { assertEquals(0, count(text), "“$text” is on the screen") }

    /** Presses by what it says. The gesture is the one a screen reader uses, so every button has to work for that too. */
    private fun press(text: String) = soon { rule.onAllNodes(hasText(text)).onLast().performSemanticsAction(SemanticsActions.OnClick) }
    private fun pressLabel(label: String) = soon { if (rule.onAllNodes(hasContentDescription(label)).fetchSemanticsNodes().isEmpty()) error("No “$label” here. This is: ${words()}"); rule.onAllNodes(hasContentDescription(label)).onFirst().performSemanticsAction(SemanticsActions.OnClick) }
    private fun type(label: String, text: String) = soon { rule.onNode(hasContentDescription(label) and hasSetTextAction()).performTextInput(text) }

    private fun welcomed(vararg seen: String) = app.graph.settings.update { it.copy(welcomed = true, seen = setOf("tour", "ring", "call", "sign", "pick", "focus", "answer", "ways", "parts", "hours", "big-days") - seen.toSet()) }

    // ---- the first minutes

    @Test fun `the first start goes from the glass to a tour of the whole app`() = open(Route.Today) {
        sees("Bring your day")
        pressLabel("Swipe up to start")
        pass(4000)
        sees("Meet RESOLVE")
        press("Set up my day")
        settle()
        sees("your day happen?")
        type("Your name", "Ada")
        press("Next")
        settle()
        sees("silence your alarms")
        press("Later")
        settle()

        val tips = Guide.Tour - Guide.Ring
        tips.forEachIndexed { i, tip ->
            sees(tip.title)
            press(if (i == tips.lastIndex) "Start my day" else "Next")
            settle()
        }
        missing(tips.last().title)
        assertEquals("Ada", app.graph.settings.now.name)
        soon { assertTrue(Guide.TOUR in app.graph.settings.now.seen, "the tour does not come back by itself") }
        sees("Sign the day")
    }

    @Test fun `the tour can be skipped, and asked for again`() {
        welcomed("tour")
        open(Route.Settings) {
            rule.onNode(hasText("Show the tips again")).performScrollTo()
            press("Show the tips again")
            settle()
            sees("Your day starts here")
            press("Skip")
            settle()
            missing("Your day starts here")
            assertTrue(Guide.TOUR in app.graph.settings.now.seen)
        }
    }

    @Test fun `each part of the app introduces itself once`() {
        now { store.add(Item(day = today, title = "Call landlord", start = LocalTime.of(17, 0), minutes = 15)) }
        welcomed("sign")
        open(Route.Sign(today.route)) {
            settle(40)
            sees(Guide.Signing.title)
            press("Got it")
            settle()
            missing(Guide.Signing.title)
        }
        open(Route.Sign(today.route)) {
            settle(40)
            missing(Guide.Signing.title)
        }
    }

    // ---- a day

    @Test fun `a day from the first typed line to resolved`() {
        welcomed()
        open(Route.Today) {
            sees("Nothing signed")
            pressLabel("Add something")
            settle()
            type("What needs doing", "Call landlord today 17:00 15 min")
            settle()
            press("Add to today")
            settle()
            sees("Call landlord")
            press("Sign")
            settle()
            sees("One thing today")
            pressLabel("Swipe up to sign")
            settle(40)
            soon { assertTrue(now { store.day(today).first() }.signed) }
            sees("One thing left")

            press("Start")
            // It is planned for later today, so that is asked.
            press("Start now")
            settle()
            soon { assertEquals(State.RUNNING, now { store.items(today).first().single() }.state) }
            app.now.time = app.now.time.plusMinutes(12)
            press("Done")
            settle(60)
            soon { assertEquals(State.DONE, now { store.items(today).first().single() }.state) }
            assertEquals(12, now { store.items(today).first().single() }.tookMinutes)
            sees("Resolved")
            sees("One done")
            press("See Wednesday")
            settle()
            sees("Wednesday 10")
        }
    }

    @Test fun `the last thing goes from the timer straight to the resolved day`() {
        val id = now { store.add(Item(day = today, title = "Call landlord", start = LocalTime.of(17, 0), minutes = 15)) }
        now { store.sign(today, store.items(today).first()); store.start(id) }
        welcomed()
        alive(Route.Focus(id)) {
            press("Done")
            var looks = 0
            while (count("Resolved") == 0 && looks++ < 200) {
                pass(50)
                assertEquals(0, count("How it went"), "Today is there for a moment, and gone again")
            }
            sees("One done")
        }
    }

    @Test fun `what is asked to ring until it is answered is a must when the day is signed`() {
        welcomed()
        open(Route.Today) {
            pressLabel("Add something")
            settle()
            type("What needs doing", "Stretch today 17:00 10 min must")
            settle()
            sees("That makes it a must")
            press("Add to today")
            settle()
            press("Sign")
            settle()
            sees("and it is a must")
            // A second thought on the way: three calls are enough, or rather not.
            val item = now { store.items(today).first().single() }
            now { store.edit(item.copy(level = Level.FIRM, must = false)) }
            sees("is it a must?")
            now { store.edit(item) }
            sees("and it is a must")
            pressLabel("Swipe up to sign")
            settle(40)
            soon { assertTrue(now { store.day(today).first() }.signed) }
        }
        assertTrue(now { store.items(today).first().single() }.must)
    }

    @Test fun `a fourth must is written down as something else`() {
        now { for (h in 9..11) store.add(Item(day = today, title = "Must $h", start = LocalTime.of(h, 0), must = true, level = Level.RELENTLESS)) }
        welcomed()
        open(Route.Add()) {
            type("What needs doing", "Stretch today 17:00 10 min must")
            settle()
            press("Add to today")
            settle()
            soon { assertFalse(now { store.items(today).first() }.single { it.title == "Stretch" }.must) }
            sees("that day has three already")
        }
    }

    @Test fun `only a finger that lets go signs the day`() {
        now { store.add(Item(day = today, title = "Call landlord", start = LocalTime.of(17, 0), minutes = 15)) }
        welcomed()
        open(Route.Sign(today.route)) {
            settle(20)
            val dome = rule.onNode(hasContentDescription("Swipe up to sign"))
            val far = Offset(0f, -300f * app.resources.displayMetrics.density)
            // The swipe that goes home starts on the glass too. Android takes the finger away half way.
            dome.performTouchInput { down(center); moveBy(far); cancel() }
            settle(30)
            assertFalse(now { store.day(today).first() }.signed)
            // A slow phone only sees where the finger landed and where it left.
            dome.performTouchInput { down(center); updatePointerBy(0, far); up() }
            settle(40)
            soon { assertTrue(now { store.day(today).first() }.signed) }
        }
    }

    @Test fun `a finger that slips and presses twice means it once`() {
        welcomed()
        open(Route.Settings) {
            pressLabel("Back")
            settle()
            pressLabel("Add something")
            settle()
            type("What needs doing", "Buy milk")
            settle()
            val add = rule.onAllNodes(hasText("Add to today")).onLast()
            add.performTouchInput { click(); advanceEventTime(120); click() }
            settle(40)
            soon { assertEquals(listOf("Buy milk"), now { store.items(today).first() }.map { it.title }) }
            sees("Sign")
        }
    }

    @Test fun `closing the day gives every open thing one answer`() {
        now { Seed.fill(app); store.done(Seed.id(app, "Edit video script")) }
        welcomed()
        app.now.time = today.atTime(21, 0)
        val read = now { Seed.id(app, "Read 30 pages") }
        open(Route.Answer(day = today.route)) {
            sees("One left")
            missing("Move it to")
            press("Move")
            settle()
            press("Too tired")
            settle()
            press("Move to tomorrow")
            settle(60)
            sees("Resolved")
        }
        assertEquals(State.MOVED, now { store.item(read).first()!! }.state)
        assertTrue(now { store.items(today.plusDays(1)).first() }.any { it.title == "Read 30 pages" })
        assertTrue(now { store.day(today).first() }.closed)
    }

    @Test fun `a wrong answer can be taken back`() {
        now { Seed.fill(app) }
        welcomed()
        open(Route.Answer(item = now { Seed.id(app, "Edit video script") })) {
            press("Drop")
            settle()
            press("Drop it")
            settle(6)
            soon { assertEquals(State.DROPPED, now { store.item(Seed.id(app, "Edit video script")).first()!! }.state) }
            press("Undo")
            settle()
            soon { assertFalse(now { store.item(Seed.id(app, "Edit video script")).first()!! }.state.answered) }
        }
    }

    @Test fun `nothing starts long before its time by accident, and no length is made up`() {
        app.now.time = today.atTime(16, 58)
        welcomed()
        open(Route.Add()) {
            type("What needs doing", "Pray today 23:55")
            sees("Not set")
            sees("the timer counts up")
            press("Add to today")
            settle()
        }
        val id = now { store.items(today).first().single().id }
        fun item() = now { store.item(id).first()!! }
        assertEquals(0, item().minutes)
        now { store.sign(today, listOf(item())) }
        open(Route.Today) {
            sees("Next, 23:55")
            press("Start")
            sees("Pray is at 23:55")
            press("Wait for 23:55")
            settle()
            assertEquals(State.OPEN, item().state)
            press("Start")
            press("Start now")
            settle()
            soon { assertEquals(State.RUNNING, item().state) }
            sees("Since 16:58")
            missing("Time is up")
            app.now.time = app.now.time.plusMinutes(3)
            press("Wait for 23:55")
            settle()
            soon { assertEquals(State.OPEN, item().state) }
            sees("Next, 23:55")
        }
    }

    @Test fun `something that runs waits again when it gets a later time`() {
        now { Seed.fill(app) }
        welcomed()
        val id = now { Seed.id(app, "Edit video script") }
        assertEquals(State.RUNNING, now { store.item(id).first()!! }.state)
        open(Route.Add(item = id)) {
            press("16:00")
            soon { rule.onNode(hasContentDescription("Hour")).performSemanticsAction(SemanticsActions.SetProgress) { it(20f) } }
            press("Use 20:00")
            sees("When you save, the timer stops and it waits for 20:00")
            press("Save")
            sees("It starts again at 20:00")
            soon { assertEquals(State.OPEN to LocalTime.of(20, 0), now { store.item(id).first()!! }.run { state to start }) }
        }
    }

    @Test fun `an open item has a menu`() {
        now { Seed.fill(app) }
        welcomed()
        open(Route.Today) {
            press("Read 30 pages")
            settle()
            sees("Move or drop")
            press("Change")
            settle()
            sees("Change item")
        }
    }

    // ---- the year

    @Test fun `a goal with its number and its first step`() {
        welcomed()
        open(Route.Goals) {
            sees("No goals yet")
            press("Set your first goal")
            settle()
            type("Goal for the year", "Half marathon")
            type("How many", "20")
            type("Of what", "runs")
            type("The step", "Run 5 km")
            settle()
            for (day in listOf("Tuesday", "Thursday", "Saturday")) { rule.onNode(hasContentDescription(day)).performScrollTo(); pressLabel(day) }
            settle()
            press("Set the goal")
            settle()
            sees("20 runs")
        }
        val aim = now { store.aims().first().single() }
        assertEquals("Half marathon", aim.goal.title)
        assertEquals(20.0, aim.target.amount)
        assertEquals(3, aim.steps.single().days.size)
        assertEquals(0.0, aim.pace(today).behind, "a goal set today is not behind already")
    }

    @Test fun `a slipping goal is planned again with one tap`() {
        now { Seed.fill(app) }
        welcomed()
        val id = now { store.aims().first().first { it.goal.title == "Half marathon" }.target.id }
        open(Route.Review(id)) {
            sees("5 behind the plan")
            press("Aim lower")
            settle()
            press("Aim for 29 runs")
            settle()
            soon { assertEquals(29.0, now { store.aims().first().first { it.target.id == id } }.target.amount) }
        }
    }

    @Test fun `a quarter is closed target by target`() {
        now { Seed.fill(app) }
        welcomed()
        app.now.time = java.time.LocalDate.of(2027, 3, 28).atTime(18, 0)
        open(Route.Week) {
            sees("Close Q1 first")
            press("Close Q1")
            settle()
            sees("fell short")
            // The first one is let go, and the others go on with what is left of them.
            soon { rule.onAllNodes(hasText("Let go")).onFirst().performSemanticsAction(SemanticsActions.OnClick) }
            settle()
            sees("It ends here")
            press("Close Q1")
            settle()
            sees("Q2 asks for")
        }
        val all = now { store.aims().first() }
        assertEquals(1, all.count { it.target.state == TargetState.RELEASED })
        assertEquals(2, all.count { it.target.state == TargetState.ROLLED_OVER })
        val next = all.filter { it.target.state == TargetState.ACTIVE && it.target.quarter.number == 2 }
        assertEquals(2, next.size)

        open(Route.PlanQuarter(2027, 2)) {
            val aim = next.first { it.steps.any { step -> step.days.isNotEmpty() } }
            rule.onNode(hasContentDescription("${aim.goal.title} in Q2")).performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
            settle()
            press("Sign Q2")
            settle()
            sees("Q2 is signed")
            soon { assertTrue(now { store.aims().first() }.single { it.target.id == aim.target.id }.target.amount != aim.target.amount) }
        }
        assertTrue("plan-2027-2" in app.graph.settings.now.seen)
    }

    @Test fun `a new quarter opens once, with its own light`() {
        now { Seed.fill(app) }
        welcomed("weeks")
        app.now.time = java.time.LocalDate.of(2027, 4, 2).atTime(8, 0)
        open(Route.Today) {
            settle(60)
            sees("Q2 is open")
            press("Plan Q2")
            settle()
            sees("for Q2")
        }
        open(Route.Today) { settle(20); missing("Q2 is open") }
        open(Route.QuarterLight) {
            sees("Rose")
            soon { rule.onNode(hasContentDescription("Ice")).performSemanticsAction(SemanticsActions.OnClick) }
            settle()
            assertEquals(4, app.graph.settings.now.light)
            press("Change with the quarter")
            settle()
            assertEquals(null, app.graph.settings.now.light)
        }
        // The tips can be asked for again without opening the quarter again.
        open(Route.Settings) { press("Show the tips again"); settle() }
        assertTrue("turn-2027-2" in app.graph.settings.now.seen)
    }

    // ---- the alarm

    @Test fun `pulling the glass up starts what the alarm is about`() {
        now { Seed.fill(app, signed = false); Seed.sign(app) }
        welcomed()
        val id = now { Seed.id(app, "Write case study 3") }
        app.now.time = today.atTime(9, 6)
        ActivityScenario.launch<AlarmActivity>(AppDoors(app).alarm(Ring(id, Stage.FULL_ALARM, app.now.time))).use {
            pass(600)
            sees("6 min late")
            sees("Write case study 3")
            pressLabel("Swipe up to start")
            pass(1200)
            sees("09:06 to 10:36")
            soon { assertEquals(State.RUNNING, now { store.item(id).first()!! }.state) }
        }
    }

    /** Half a second a step, the way an accelerometer feels someone walk. */
    private fun walk(steps: Int) {
        val sensors = app.getSystemService(SensorManager::class.java)
        repeat(steps * 26) {
            clock += 20
            val push = max(0.0, sin(2 * PI * clock / 520)) * 3.4 - 1
            shadowOf(sensors).sendSensorEventToListeners(
                SensorEventBuilder.newBuilder().setSensor(sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)!!).setValues(floatArrayOf(0f, 0f, (9.81 + push).toFloat())).setTimestamp(clock * 1_000_000).build(),
            )
        }
    }
    private var clock = 10_000L

    @Test fun `an alarm that wants twenty steps stays locked until they are walked`() {
        now { Seed.fill(app, signed = false); Seed.sign(app) }
        welcomed()
        Seed.senses(app)
        val id = now { Seed.id(app, "Run 5 km") }
        now { store.edit(store.item(id).first()!!.copy(stop = Stop.STEPS)); app.graph.alarms.sync() }
        app.now.time = today.atTime(6, 36)
        ActivityScenario.launch<AlarmActivity>(AppDoors(app).alarm(Ring(id, Stage.FULL_ALARM, app.now.time))).use {
            pass(600)
            sees("Walk 20 steps to stop it")
            // There is nothing to press, but it can still be moved or dropped.
            rule.onNode(hasContentDescription("Still locked")).assertIsNotEnabled()
            sees("Move")
            walk(8)
            pass(300)
            sees("of 20")
            assertEquals(State.OPEN, now { store.item(id).first()!! }.state)
            walk(16)
            pass(600)
            sees("You are up")
            pressLabel("Swipe up to start")
            pass(1200)
            soon { assertEquals(State.RUNNING, now { store.item(id).first()!! }.state) }
        }
    }

    @Test fun `without the camera an alarm that wants a code ends with a swipe`() {
        now { Seed.fill(app, signed = false); Seed.sign(app) }
        welcomed()
        val id = now { Seed.id(app, "Run 5 km") }
        now { store.edit(store.item(id).first()!!.copy(stop = Stop.CODE)); app.graph.alarms.sync() }
        app.graph.settings.update { it.copy(stopCode = "4006381333931") }
        app.now.time = today.atTime(6, 36)
        ActivityScenario.launch<AlarmActivity>(AppDoors(app).alarm(Ring(id, Stage.FULL_ALARM, app.now.time))).use {
            pass(600)
            sees("Run 5 km")
            rule.onNode(hasContentDescription("Swipe up to start")).assertIsEnabled()
        }
    }

    // ---- the extras

    @Test fun `how an alarm stops is chosen and tried on the item, and nothing typed is lost on the way`() {
        now { Seed.fill(app) }
        welcomed()
        Seed.senses(app)
        val id = now { Seed.id(app, "Read 30 pages") }
        open(Route.Add(item = id)) {
            sees("Swipe up")
            press("Parts")
            settle()
            type("Water and stretch 5\nRead ten pages 10\nShower 5", "Read 20\nWrite down one line")
            settle()
            press("Use them, 25 min")
            settle()
            sees("Two parts, 25 min")
            press("How it stops")
            settle()
            press("Walk 20 steps")
            settle()
            press("Try it")
            settle()
            sees("This is how it ends")
            rule.mainClock.autoAdvance = false
            walk(24)
            pass(600)
            pressLabel("Swipe up to end it")
            pass(900)
            settle()
            sees("How it stops")
            press("Done")
            settle()
            sees("Two parts, 25 min")
            press("Save")
            settle()
            val item = now { store.item(id).first()!! }
            assertEquals(Stop.STEPS, item.stop)
            assertEquals(listOf(Part("Read", 20), Part("Write down one line", 5)), item.parts)
            assertEquals(25, item.minutes)
        }
    }

    @Test fun `a code can be made and printed`() {
        welcomed()
        open(Route.StopCode) {
            sees("Any code will do")
            press("Make one to print")
            settle()
            val code = app.graph.settings.now.stopCode!!
            assertTrue(code.startsWith("RESOLVE-"))
            press("Send the picture")
            soon { assertEquals(Intent.ACTION_CHOOSER, shadowOf(app).nextStartedActivity?.action) }
            assertEquals(code, app.graph.settings.now.stopCode)
        }
    }

    @Test fun `a routine goes from one part to the next`() {
        val id = now { Seed.fill(app); Seed.routine(app) }
        welcomed()
        open(Route.Focus(id)) {
            seesLabel("Read ten pages, ")
            sees("2 of 4")
            press("Next: plan the first must")
            settle()
            sees("3 of 4")
            press("Next: shower, no phone")
            settle()
            sees("the last one")
            press("Done")
            soon { assertEquals(State.DONE, now { store.item(id).first()!! }.state) }
        }
    }

    @Test fun `two minutes are a real start, and enough for now is an honest move`() {
        val id = now { Seed.fill(app); Seed.moved(app) }
        welcomed()
        open(Route.Today) {
            press("Moved three times. Just do two minutes")
            settle()
            sees("Do two minutes of it")
            press("Start two minutes")
            settle()
            sees("Just begin")
            soon { assertEquals(State.RUNNING, now { store.item(id).first()!! }.state) }
            app.now.time = app.now.time.plusSeconds(121)
            now { store.edit(store.item(id).first()!!) }
            settle()
            sees("Two minutes done")
            press("Enough for now")
            settle()
            val old = now { store.item(id).first()!! }
            assertEquals(State.MOVED, old.state)
            val copy = now { store.item(old.movedTo!!).first()!! }
            assertEquals(5, copy.minutes, "it had to get smaller after three moves")
            assertEquals(today.plusDays(1), copy.day)
        }
    }

    @Test fun `why it matters is recorded, kept and deleted`() {
        now { Seed.fill(app) }
        welcomed()
        Seed.senses(app)
        val goal = now { store.goals().first().first() }
        fun files() = Backups.voiceFolder(app).listFiles().orEmpty().map { it.name }
        alive(Route.Voice(goal.id)) {
            sees("Say why it matters")
            val glass = rule.onNode(hasContentDescription("Record", substring = true))
            glass.performSemanticsAction(SemanticsActions.OnClick)
            pass(300)
            sees("Listening")
            // A tap is not a recording.
            rule.onNode(hasContentDescription("Stop recording")).performSemanticsAction(SemanticsActions.OnClick)
            pass(300)
            sees("Hold a little longer")
            assertEquals(emptyList(), files())

            glass.performSemanticsAction(SemanticsActions.OnClick)
            pass(2500)
            // Nothing is really recorded here, so the file comes from the test.
            File(Backups.voiceFolder(app), "goal-${goal.id}-${app.now.ms()}.m4a").also { it.writeText("voice"); ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(it.path), ShadowMediaPlayer.MediaInfo(2500, 0)) }
            rule.onNode(hasContentDescription("Stop recording")).performSemanticsAction(SemanticsActions.OnClick)
            pass(600)
            sees("You said why")
            soon { assertEquals(files().single(), now { store.goals().first().first() }.voice) }
            pressLabel("Delete it")
            pass(600)
            press("Delete it")
            pass(600)
            sees("Say why it matters")
            soon { assertEquals(null to emptyList(), now { store.goals().first().first() }.voice to files()) }
        }
    }

    @Test fun `something at a bad hour is moved to a better one with one tap`() {
        val id = now { Seed.year(app, LocalDate.of(2027, 4, 6)); Seed.badHour(app) }
        welcomed()
        open(Route.BestHours) {
            sees("from 09:00 to 11:00")
            sees("Case study 4 sits at 14:00")
            press("Move it to 10:00")
            settle()
            sees("Case study 4 is at 10:00 now")
            assertEquals(LocalTime.of(10, 0), now { store.item(id).first()!! }.start)
        }
    }

    @Test fun `the work before a big day finds its own days`() {
        now { Seed.fill(app); Seed.bigDays(app) }
        welcomed()
        open(Route.Today) {
            press("Networks exam")
            settle()
            sees("Four blocks left")
            press("Plan them")
            settle()
            sees("All are planned")
            val planned = now { store.prep().first() }.values.flatten().filter { !it.state.answered }
            assertEquals(4, planned.size)
            assertTrue(planned.all { it.day > today && it.day < today.plusDays(10) })
            // A tap on a smaller glass brings it to the front.
            pressLabel("Half marathon, in 117 days")
            settle()
            sees("No work planned before it")
        }
    }

    @Test fun `a missed must says what it costs`() {
        now { Seed.fill(app); Seed.jar(app) }
        welcomed()
        open(Route.Answer(item = now { Seed.id(app, "Read 30 pages") })) {
            press("Drop")
            settle()
            sees("₦1,000 goes into the jar")
            press("Not needed")
            settle()
            missing("goes into the jar")
        }
    }

    // ---- promises

    @Test fun `an Infinix has one more setting, and the app has to be told about it`() {
        ShadowBuild.setManufacturer("INFINIX MOBILITY LIMITED")
        ShadowBuild.setBrand("Infinix")
        welcomed()
        open(Route.AlarmCheck()) {
            sees("This phone closes apps that are not on its list")
            pressLabel("Fix auto start")
            settle()
            sees("Switch RESOLVE on in the list")
            press("It is on")
            settle()
            sees("You said it is on")
        }
    }

    @Test fun `a setting that was opened and not fixed says what to look for`() {
        welcomed()
        open(Route.AlarmCheck()) {
            sees("Can stop RESOLVE at night")
            missing("Choose RESOLVE in the list")
            pressLabel("Fix battery saver")
            settle()
            sees("Choose RESOLVE in the list")
            val opened = generateSequence { shadowOf(app).nextStartedActivity }.map { it.action }.toList()
            assertTrue(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS in opened, "$opened")
        }
    }

    @Test fun `the app can not reach the internet`() {
        val wanted = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertTrue(Manifest.permission.USE_EXACT_ALARM in wanted, "the merged manifest was read")
        assertFalse(Manifest.permission.INTERNET in wanted)
        assertFalse(Manifest.permission.ACCESS_NETWORK_STATE in wanted)
    }

    @Test fun `the alarms need no clock and no calendar app`() {
        val wanted = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        for (other in listOf(Manifest.permission.SET_ALARM, Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) assertFalse(other in wanted, other)
    }

    @Test fun `the wake-up alarm on a day signed at night only asks to get up`() {
        now { app.graph.settings.update { it.copy(wakeAlarm = true) }; Seed.fill(app, signed = false) }
        app.now.time = today.atTime(0, 20)
        now { Seed.sign(app) }
        welcomed()
        val wake = app.graph.settings.now.hours.wake
        app.now.time = today.atTime(wake)
        ActivityScenario.launch<AlarmActivity>(AppDoors(app).alarm(Ring(null, Stage.WAKE, app.now.time))).use {
            pass(600)
            sees("Time to get up")
            pressLabel("Swipe up to get up")
            pass(1200)
            soon { assertEquals(today, app.graph.settings.now.up) }
        }
    }

    @Test fun `the About page leads to the one who made it`() {
        welcomed()
        open(Route.About) {
            sees("Made by $MAKER")
            press("See my portfolio")
            press("Work with me")
            settle()
            val opened = generateSequence { shadowOf(app).nextStartedActivity }.mapNotNull { it.dataString }.toList()
            assertTrue(PORTFOLIO in opened, "$opened")
            assertTrue(opened.any { it.startsWith("mailto:$MAIL") }, "$opened")
        }
    }

    @Test fun `only pages of the app can be asked for`() {
        assertNull(AppDoors.routeOf(Intent().putExtra("open", "not a page")))
        assertNull(AppDoors.routeOf(Intent()))
        assertEquals(Route.Add(text = "Buy milk"), AppDoors.routeOf(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, " Buy milk ")))
        val focus = Route.Focus(12)
        assertEquals(focus, AppDoors.routeOf(AppDoors(app).to(focus)))
    }

    // ---- days in a row, and the turn of a year

    /** Closes the last [n] days before today, one thing on each. */
    private fun closed(n: Int) = now {
        val back = app.now.time
        for (i in n downTo 1) {
            val day = today.minusDays(i.toLong())
            app.now.time = day.atTime(8, 0)
            store.sign(day, listOf(Item(day = day, title = "Read", start = LocalTime.of(9, 0), minutes = 20, must = true)))
            store.done(store.items(day).first().single().id)
        }
        app.now.time = back
    }

    @Test fun `closing today adds a link, and a missed day uses up a spare`() {
        welcomed()
        closed(6)
        now { store.sign(today, listOf(Item(day = today, title = "Pay the bill", minutes = 10))) }
        open(Route.Today) {
            pressLabel("Your streak, 6 days in a row")
            settle(30)
            sees("6 days in a row")
            sees("Close today to make it 7")
            pressLabel("Best, 6")
            settle(20)
            sees("One week")
            sees("1 day to go. You are at 6.")
            press("14"); settle()
            sees("8 days to go. You are at 6.")
        }
        now { store.done(store.items(today).first().single().id) }
        assertEquals(1, now { store.history(today).first() }.chain.spares)
        // Two days later nothing was signed in between, and the spare link holds it.
        app.now.time = app.now.time.plusDays(2)
        open(Route.Streak) {
            settle(30)
            sees("7 days in a row")
            pressLabel("Spare links, 0")
            settle()
            sees("You have none yet.")
        }
    }

    @Test fun `the first open in a new year starts with the first light, once`() {
        welcomed()
        app.now.time = LocalDate.of(2027, 12, 31).atTime(20, 0)
        now { store.sign(LocalDate.of(2027, 12, 31), listOf(Item(day = LocalDate.of(2027, 12, 31), title = "Read", minutes = 20))) }
        alive(Route.Today) {
            sees("The last day of 2027")
            press("The last day of 2027")
            pass(1500)
            sees("four hours left")
            press("Go to midnight")
            pass(1500)
            // Before midnight it only waits.
            rule.onNode(hasContentDescription("The sun waits for midnight")).assertIsNotEnabled()
            missing("First light")
        }
        app.now.time = LocalDate.of(2028, 1, 1).atTime(7, 0)
        alive(Route.Today) {
            pass(1500)
            sees("Bring the year")
            pressLabel("Pull up the sun")
            pass(4500)
            sees("First light")
            sees("The first of 366.")
            press("Open the year")
            pass(1500)
            sees("for 2028")
        }
        alive(Route.Today) {
            pass(1500)
            sees("Choose what 2028 is for")
            missing("Bring the year")
        }
    }

    @Test fun `a year is chosen and signed`() {
        welcomed()
        app.now.time = LocalDate.of(2027, 12, 30).atTime(18, 0)
        now {
            store.plant(Goal(title = "24 books", year = 2027), Target(goalId = 0, title = "Six books", amount = 6.0, unit = "books", quarter = Quarter(2027, 4)), Step(title = "Read", days = DayOfWeek.entries.toSet(), from = today.minusDays(30)))
            store.plant(Goal(title = "50 videos", year = 2028), Target(goalId = 0, title = "13 videos", amount = 13.0, unit = "videos", quarter = Quarter(2028, 1)))
        }
        alive(Route.Goals) {
            press("Choose what 2028 is for")
            pass(2000)
            sees("One thing")
            press("24 books")
            pass(800)
            sees("Two things")
            press("Sign 2028")
            pass(1500)
            sees("2028 is for")
            pressLabel("Swipe up to sign 2028")
            pass(4500)
            sees("Signed")
            sees("It starts on Saturday.")
            press("Plan Q1")
            pass(800)
        }
        assertTrue(now { store.year(2028).first() }.signed)
        assertEquals(setOf("24 books", "50 videos"), now { store.goals().first() }.filter { it.year == 2028 }.map { it.title }.toSet())
    }

    @Test fun `a sealed letter can not be read before its day`() {
        welcomed()
        app.now.time = LocalDate.of(2028, 1, 1).atTime(9, 0)
        alive(Route.Letter(2028)) {
            pass(1200)
            type("Your letter", "By now the race is run.")
            pass(1200)
            pressLabel("Swipe up to seal it")
            pass(3000)
            sees("Sealed until")
            missing("By now the race is run.")
        }
        assertTrue(now { store.year(2028).first() }.sealed)
        app.now.time = LocalDate.of(2028, 12, 31).atTime(9, 0)
        alive(Route.Letter(2028)) {
            pass(1200)
            sees("By now the race is run.")
            sees("Sealed on 1 January 2028.")
        }
    }
}
