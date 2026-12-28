package com.novapixelstudios.resolve

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import com.novapixelstudios.resolve.guide.Guide
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Ring
import com.novapixelstudios.resolve.planner.Stage
import com.novapixelstudios.resolve.planner.State
import com.novapixelstudios.resolve.planner.TargetState
import java.time.Duration
import java.time.LocalTime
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
import org.robolectric.shadows.ShadowBuild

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
        val end = System.nanoTime() + 10_000_000_000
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
    private fun missing(text: String) = soon { assertEquals(0, count(text), "“$text” is on the screen") }

    /** Presses by what it says. The gesture is the one a screen reader uses, so every button has to work for that too. */
    private fun press(text: String) = soon { rule.onAllNodes(hasText(text)).onLast().performSemanticsAction(SemanticsActions.OnClick) }
    private fun pressLabel(label: String) = soon { rule.onAllNodes(hasContentDescription(label)).onFirst().performSemanticsAction(SemanticsActions.OnClick) }
    private fun type(label: String, text: String) = soon { rule.onNode(hasContentDescription(label) and hasSetTextAction()).performTextInput(text) }

    private fun welcomed(vararg seen: String) = app.graph.settings.update { it.copy(welcomed = true, seen = setOf("tour", "ring", "call", "sign", "pick", "focus", "answer", "ways") - seen.toSet()) }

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
            sees("Close Q1")
            repeat(3) { press("Roll over"); settle() }
            missing("Close Q1")
            rule.onNode(hasText("Q1 on one card")).assertExists()
        }
        val all = now { store.aims().first() }
        assertEquals(3, all.count { it.target.state == TargetState.ROLLED_OVER })
        assertEquals(3, all.count { it.target.state == TargetState.ACTIVE && it.target.quarter.number == 2 })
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

    @Test fun `only pages of the app can be asked for`() {
        assertNull(AppDoors.routeOf(Intent().putExtra("open", "not a page")))
        assertNull(AppDoors.routeOf(Intent()))
        assertEquals(Route.Add(text = "Buy milk"), AppDoors.routeOf(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, " Buy milk ")))
        val focus = Route.Focus(12)
        assertEquals(focus, AppDoors.routeOf(AppDoors(app).to(focus)))
    }
}
