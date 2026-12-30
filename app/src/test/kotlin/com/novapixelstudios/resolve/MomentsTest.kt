package com.novapixelstudios.resolve

import android.graphics.Bitmap
import android.graphics.Canvas
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.novapixelstudios.resolve.data.Theme
import com.novapixelstudios.resolve.design.asOldPhone
import com.novapixelstudios.resolve.design.oneGradient
import com.novapixelstudios.resolve.planner.Ring
import com.novapixelstudios.resolve.planner.Stage
import com.novapixelstudios.resolve.planner.Stop
import java.io.File
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowDialog

/** Draws the moments that need a hand: the welcome, the tour, a pull on the glass, the full alarm. Only runs when SHOTS names a folder. */
@RunWith(RobolectricTestRunner::class)
class MomentsTest {
    // The newer rule never starts the app here: it waits for a frame, and the start screen waits for the app.
    @Suppress("DEPRECATION")
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val folder = System.getenv("SHOTS")
    private val theme = Theme.valueOf((System.getenv("THEMES") ?: "DARK").substringBefore(","))

    @Before fun wanted() {
        assumeTrue(folder != null)
        asOldPhone = System.getenv("OLD") != null
        if (System.getenv("OLD") == "8") oneGradient = true
    }

    /** Lets time go by in small steps. Some of these moments never come to rest, so nothing here waits for that. */
    private fun pass(ms: Long) {
        rule.mainClock.autoAdvance = false
        repeat((ms / 50).toInt()) { rule.mainClock.advanceTimeBy(50); Thread.sleep(4); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
    }

    /** The start screen holds the first frame back until the data is there. */
    private fun opened() {
        rule.mainClock.autoAdvance = true
        repeat(20) { Thread.sleep(20); rule.waitForIdle() }
    }

    /** The page, and a sheet over it when one is open: that is a window of its own, over a page that Android dims. */
    private fun keep(name: String) {
        // A page that has just begun to fade is missing in the first picture, and there in the second.
        rule.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap().recycle()
        val page = rule.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap()
        val picture = createBitmap(page.width, page.height)
        Canvas(picture).apply {
            drawBitmap(page, 0f, 0f, null)
            ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.let { drawColor(0x99000000.toInt()); it.draw(this) }
        }
        val file = File(folder, "${theme.name.lowercase()}/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        page.recycle()
        picture.recycle()
    }

    private var rolled = 0

    /** A film: a picture every [step] ms, with the time as its name. The memory of a picture is not on the heap, so nothing frees it by itself. */
    private fun roll(film: String, ms: Int, step: Int = 40) = repeat(ms / step) {
        rule.mainClock.advanceTimeBy(step.toLong()); Thread.sleep(3); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step.toLong()))
        keep("$film/%05d".format(rolled))
        rolled += step
        if (rolled / step % 6 == 0) System.gc()
    }

    /** A finger starts slowly, moves fast in the middle and slows down again. Then the glass flies on. */
    private fun swipe(film: String, dome: SemanticsNodeInteraction, far: Float) {
        dome.performTouchInput { down(center) }
        val e = { t: Float -> t * t * (3 - 2 * t) }
        for (i in 1..44) { dome.performTouchInput { moveBy(Offset(0f, -far * density * (e(i / 44f) - e((i - 1) / 44f))), delayMillis = 20) }; roll(film, 20, 20) }
        roll(film, 160)
        dome.performTouchInput { up() }
        roll(film, 800, 20)
    }

    private fun tap(text: String) = rule.onAllNodes(hasText(text)).onLast().performClick()

    @Test fun welcome() {
        app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Today)).use {
            opened(); pass(1500); keep("01-welcome")
            val dome = rule.onNode(hasContentDescription("Swipe up to start"))
            dome.performTouchInput { down(center); moveBy(Offset(0f, -60f * density)); moveBy(Offset(8f * density, -80f * density)) }
            pass(300); keep("02-welcome-pulled")
            dome.performTouchInput { up() }
            pass(900); keep("03-name-through-the-lens")
            pass(4500); keep("04-tasks-float-out")
            tap("Set up my day"); pass(1500); keep("40-set-up-first")
            tap("Next"); pass(1500); keep("41-alarm-check-first")
            tap("Later"); pass(2500); keep("42-tour-1")
        }
    }

    /** The longest the alarm check gets: a phone that closes apps, after a first try. */
    @Test fun alarmCheck() {
        ShadowBuild.setBrand("Infinix")
        app.graph.settings.update { it.copy(theme = theme, welcomed = true, plainGlass = System.getenv("PLAIN") != null) }
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.AlarmCheck())).use {
            opened(); pass(900)
            for (fix in listOf("Fix auto start", "Fix battery saver")) rule.onNode(hasContentDescription(fix)).performClick()
            pass(900); keep("43-alarm-check-help")
        }
    }

    @Test fun tour() {
        runBlocking { Seed.fill(app) }
        app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Settings)).use {
            opened()
            rule.onNode(hasText("Show the tips again")).performScrollTo().performClick()
            for (i in 1..8) { pass(2200); keep("50-tour-$i"); tap(if (i < 8) "Next" else "Start my day") }
            pass(1200); keep("50-tour-9")
        }
    }

    /** Many pictures, for the moving picture in the README. Only runs when FILM is set as well, because it takes minutes. */
    @Test fun film() {
        assumeTrue(System.getenv("FILM") != null)
        runBlocking { Seed.fill(app, signed = false) }
        app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Sign(Seed.today.route))).use {
            opened(); pass(1500)
            roll("film-sign", 600)
            swipe("film-sign", rule.onNode(hasContentDescription("Swipe up to sign")), 250f)
            roll("film-sign", 3600)
        }
    }

    /** The same for the alarm. */
    @Test fun filmAlarm() {
        assumeTrue(System.getenv("FILM") != null)
        runBlocking { Seed.fill(app, signed = false); app.now.time = Seed.today.atTime(6, 0); Seed.sign(app) }
        app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
        val id = runBlocking { Seed.id(app, "Write case study 3") }
        app.now.time = Seed.today.atTime(9, 6)
        ActivityScenario.launch<AlarmActivity>(AppDoors(app).alarm(Ring(id, Stage.FULL_ALARM, app.now.time))).use {
            pass(1300)
            roll("film-alarm", 1000)
            swipe("film-alarm", rule.onNode(hasContentDescription("Swipe up to start")), 250f)
            roll("film-alarm", 1000)
        }
    }

    @Test fun alarm() {
        runBlocking { Seed.fill(app, signed = false); val list = app.graph.store; app.now.time = Seed.today.atTime(6, 0) }
        app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
        val id = runBlocking {
            Seed.sign(app)
            Seed.id(app, "Write case study 3")
        }
        app.now.time = Seed.today.atTime(9, 6)
        ActivityScenario.launch<AlarmActivity>(AppDoors(app).alarm(Ring(id, Stage.FULL_ALARM, app.now.time))).use {
            pass(1300); keep("17-full-alarm")
            val dome = rule.onNode(hasContentDescription("Swipe up to start"))
            dome.performTouchInput { down(center); moveBy(Offset(0f, -60f * density)); moveBy(Offset(0f, -120f * density)) }
            pass(200); keep("17-full-alarm-pulled")
            dome.performTouchInput { up() }
            pass(3000); keep("17-full-alarm-started")
        }
    }

    /** A step is a push up and down, half a second long. */
    private fun walk(steps: Int) {
        val sensors = app.getSystemService(SensorManager::class.java)
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)!!
        repeat(steps * 26) {
            clock += 20
            val push = kotlin.math.max(0.0, kotlin.math.sin(2 * Math.PI * clock / 520.0)) * 3.4 - 1
            shadowOf(sensors).sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(sensor).setValues(floatArrayOf(0f, 0f, (9.81 + push).toFloat())).setTimestamp(clock * 1_000_000).build())
        }
    }
    private var clock = 10_000L

    @Test fun locked() {
        runBlocking { Seed.fill(app, signed = false); app.now.time = Seed.today.atTime(6, 0) }
        Seed.senses(app)
        app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
        val ids = runBlocking {
            Seed.sign(app)
            Stop.entries.drop(1).zip(listOf("Run 5 km", "Write case study 3", "Read 30 pages")) { stop, title ->
                val item = app.graph.store.items(Seed.today).first().single { it.title == title }
                app.graph.store.edit(item.copy(stop = stop))
                stop to item.id
            }.toMap()
        }
        for ((stop, id) in ids) {
            app.now.time = runBlocking { app.graph.store.items(Seed.today).first().single { it.id == id }.start!!.let { Seed.today.atTime(it) }.plusMinutes(6) }
            runBlocking { app.graph.alarms.sync() }
            ActivityScenario.launch<AlarmActivity>(AppDoors(app).alarm(Ring(id, Stage.FULL_ALARM, app.now.time))).use {
                pass(1500); keep("70-locked-${stop.name.lowercase()}")
                if (stop != Stop.STEPS) return@use
                walk(13); pass(900); keep("71-locked-walking")
                walk(12); pass(900); keep("72-locked-open")
                pull("Swipe up to start"); pass(2600); keep("73-locked-started")
            }
        }
    }

    @Test fun extras() {
        runBlocking { Seed.fill(app); Seed.jar(app) }
        Seed.senses(app)
        app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
        val read = runBlocking { Seed.id(app, "Read 30 pages") }
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Add(item = read))).use {
            opened(); pass(900)
            choose("How it stops"); pass(1200); keep("80-how-it-stops")
            choose("Scan a code"); pass(400); keep("81-how-it-stops-code")
            choose("Done"); pass(700)
            choose("Parts"); pass(1200); keep("82-parts-empty")
            rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onLast().performTextInput("Water and stretch 5\nRead ten pages 10 min\nPlan the first must")
            pass(900); keep("83-parts")
        }
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Answer(item = read))).use {
            opened(); pass(900)
            choose("Drop"); pass(1200); keep("84-answer-with-jar")
        }
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Voice(1))).use {
            opened(); pass(900)
            rule.onNode(hasContentDescription("Record", substring = true)).performSemanticsAction(SemanticsActions.OnClick)
            pass(3400); keep("85-voice-listening")
        }
    }

    @Test fun signing() {
        runBlocking { Seed.fill(app, signed = false) }
        app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Sign(Seed.today.route))).use {
            opened(); pass(500)
            rule.onNode(hasContentDescription("Swipe up to sign")).performSemanticsAction(SemanticsActions.OnClick)
            pass(350); keep("60-signing-1")
            pass(400); keep("60-signing-2")
            pass(700); keep("60-signing-3")
            pass(2500); keep("60-signing-4")
            rule.onAllNodes(hasText("Write case study 3")).onFirst().performClick()
            pass(900); keep("61-item-sheet")
        }
    }

    private fun pull(what: String, dp: Float = 250f) = rule.onNode(hasContentDescription(what)).run {
        performTouchInput { down(center) }
        for (i in 1..10) { performTouchInput { moveBy(Offset(0f, -dp / 10 * density)) }; pass(50) }
        performTouchInput { up() }
    }

    private fun seeded() {
        runBlocking { Seed.year(app) }
        app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
    }

    @Test fun firstLight() {
        seeded()
        app.now.time = java.time.LocalDate.of(2028, 1, 1).atTime(0, 0, 9)
        // The app opens on it by itself.
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Today)).use {
            pass(4000); keep("60-first-light")
            val dome = rule.onNode(hasContentDescription("Pull up the sun"))
            dome.performTouchInput { down(center) }
            for (i in 1..8) { dome.performTouchInput { moveBy(Offset(0f, -28f * density)) }; pass(50) }
            keep("61-first-light-pulled")
            dome.performTouchInput { up() }
            pass(1200); keep("62-first-light-rising")
            pass(4200); keep("63-first-light-up")
            tap("Open the year"); pass(2500); keep("64-year-goals")
            for (title in listOf("Half marathon", "24 books", "New portfolio")) { tap(title); pass(700) }
            pass(1800); keep("65-year-goals-picked")
            tap("First client"); pass(600); keep("66-year-goals-three")
            tap("Sign 2028"); pass(1500)
            pull("Swipe up to sign 2028")
            pass(1300); keep("67-signing-the-year")
            pass(4000); keep("68-signed-the-year")
        }
        val made = runBlocking { app.graph.store.goals().first() }.filter { it.year == 2028 }.map { it.title }
        kotlin.test.assertEquals(listOf("Half marathon", "24 books", "New portfolio"), made)
    }

    @Test fun yearBook() {
        seeded()
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.YearBook(2027))).use {
            pass(3400)
            for (i in 1..6) { pass(2600); keep("70-year-book-$i"); if (i < 6) rule.onAllNodes(isRoot()).onFirst().performTouchInput { down(Offset(width * .8f, height * .45f)); up() } }
            tap("Share it"); pass(1500); Thread.sleep(600); pass(900); keep("71-year-book-share")
        }
    }

    @Test fun letter() {
        seeded()
        runBlocking { app.graph.store.writeLetter(2028, "By now the race is run.") }
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Letter(2028))).use {
            pass(3000)
            pull("Swipe up to seal it"); pass(700); keep("72-letter-sealing"); pass(2600); keep("73-letter-sealed")
        }
        kotlin.test.assertTrue(runBlocking { app.graph.store.year(2028).first() }.sealed)
    }

    @Test fun lastThing() {
        seeded()
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Today)).use {
            pass(2500)
            tap("Done"); pass(3000); keep("74-proof")
            tap("Keep it"); pass(5200); keep("75-resolved")
        }
    }

    private fun choose(text: String, which: Int = 0) = rule.onAllNodes(hasText(text))[which].performSemanticsAction(SemanticsActions.OnClick).also { pass(700) }
    private fun scroll(dp: Float) = rule.onAllNodes(isRoot()).onFirst().run {
        performTouchInput { down(center) }
        for (i in 1..10) { performTouchInput { moveBy(Offset(0f, -dp / 10 * density)) }; pass(20) }
        performTouchInput { up() }
        pass(900)
    }

    /** The last evening of a quarter, and the first morning of the next one. */
    @Test fun quarter() {
        runBlocking { Seed.year(app, java.time.LocalDate.of(2027, 3, 31)) }
        app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Goals)).use {
            pass(2500)
            tap("Close Q1"); pass(2200); keep("80-close")
            choose("Change", 2)
            rule.onNode(hasContentDescription("New portfolio in Q2")).performSemanticsAction(SemanticsActions.SetProgress) { it(5f) }; pass(500)
            choose("Let go", 1)
            scroll(400f); keep("81-close-answered")
            tap("Close Q1"); pass(3000); keep("82-plan")
            rule.onNode(hasContentDescription("Half marathon in Q2")).performSemanticsAction(SemanticsActions.SetProgress) { it(35f) }; pass(900); keep("83-plan-too-much")
            rule.onNode(hasContentDescription("Half marathon in Q2")).performSemanticsAction(SemanticsActions.SetProgress) { it(25f) }; pass(900)
            tap("Sign Q2"); pass(2500); keep("84-goals")
        }
        val aims = runBlocking { app.graph.store.aims().first() }.filter { it.target.quarter.number == 2 }
        kotlin.test.assertEquals(listOf("Half marathon" to 52.0, "New portfolio" to 6.0), aims.map { it.goal.title to it.target.amount })
        kotlin.test.assertEquals(4, aims.first().steps.single().days.size)

        app.now.time = java.time.LocalDate.of(2027, 4, 1).atTime(7, 2)
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Today)).use {
            pass(1500); keep("85-turn-1")
            pass(700); keep("85-turn-2")
            pass(500); keep("85-turn-3")
            pass(700); keep("85-turn-4")
            pass(3500); keep("85-turn-5")
            rule.onNode(hasContentDescription("The year")).performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }; pass(3500); keep("86-turn-back")
            rule.onNode(hasContentDescription("The year")).performSemanticsAction(SemanticsActions.SetProgress) { it(3f) }; pass(4500); keep("87-turn-on")
        }
    }
}
