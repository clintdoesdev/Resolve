package com.novapixelstudios.resolve

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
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
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.novapixelstudios.resolve.data.Theme
import com.novapixelstudios.resolve.planner.Ring
import com.novapixelstudios.resolve.planner.Stage
import java.io.File
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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

    @Before fun wanted() = assumeTrue(folder != null)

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
        val page = rule.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap()
        val picture = createBitmap(page.width, page.height)
        Canvas(picture).apply {
            drawBitmap(page, 0f, 0f, null)
            ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.let { drawColor(0x99000000.toInt()); it.draw(this) }
        }
        val file = File(folder, "${theme.name.lowercase()}/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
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

    /** Pictures 40 ms apart, for the moving picture in the README. Only runs when FILM is set as well, because it takes minutes. */
    @Test fun film() {
        assumeTrue(System.getenv("FILM") != null)
        runBlocking { Seed.fill(app, signed = false) }
        app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
        var n = 0
        fun roll(ms: Int) = repeat(ms / 40) { rule.mainClock.advanceTimeBy(40); Thread.sleep(3); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40)); keep("film/%03d".format(n++)) }
        ActivityScenario.launch<MainActivity>(AppDoors(app).to(Route.Sign(Seed.today.route))).use {
            opened(); pass(1500)
            roll(600)
            val dome = rule.onNode(hasContentDescription("Swipe up to sign"))
            dome.performTouchInput { down(center) }
            // A finger starts slowly, moves fast in the middle and slows down again.
            for (i in 1..22) { dome.performTouchInput { val e = { t: Float -> t * t * (3 - 2 * t) }; moveBy(Offset(0f, -250f * density * (e(i / 22f) - e((i - 1) / 22f))), delayMillis = 40) }; roll(40) }
            roll(160)
            dome.performTouchInput { up() }
            roll(4400)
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
}
