package com.novapixelstudios.resolve

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.novapixelstudios.resolve.data.Theme
import com.novapixelstudios.resolve.planner.Reason
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Opens every page over five weeks of data. With SHOTS set to a folder it also draws them, to be looked at next to the design. */
@RunWith(ParameterizedRobolectricTestRunner::class)
class ShotsTest(private val name: String, private val page: suspend (TestApp) -> Route) {
    // The newer rule never starts the app here: it waits for a frame, and the start screen waits for the app.
    @Suppress("DEPRECATION")
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val folder = System.getenv("SHOTS")

    @Test
    fun draw() {
        System.getenv("SIZE")?.let(RuntimeEnvironment::setQualifiers)
        System.getenv("FONT")?.let { RuntimeEnvironment.setFontScale(it.toFloat()) }
        runBlocking { Seed.fill(app, signed = name.take(2) !in setOf("07", "08")) }
        val to = runBlocking { page(app) }
        for (theme in (System.getenv("THEMES") ?: "DARK").split(",").map(Theme::valueOf)) {
            app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
            ActivityScenario.launch<MainActivity>(AppDoors(app).to(to)).use {
                repeat(25) { Thread.sleep(25); rule.mainClock.advanceTimeBy(120); rule.waitForIdle() }
                rule.onRoot().assertExists()
                if (folder == null) return@use
                val picture = rule.onRoot().captureToImage().asAndroidBitmap()
                val file = File(File(folder, theme.name.lowercase()).apply { mkdirs() }, "$name.png")
                file.outputStream().use { out -> picture.compress(Bitmap.CompressFormat.PNG, 100, out) }
            }
        }
    }

    companion object {
        private fun page(name: String, page: suspend (TestApp) -> Route) = arrayOf<Any>(name, page)

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun pages(): List<Array<Any>> = listOf(
            page("06-alarm-check") { Route.AlarmCheck() },
            page("07-pick-the-day") { Route.Pick(Seed.today.route) },
            page("08-sign-the-day") { Route.Sign(Seed.today.route) },
            page("09-today") { Route.Today },
            page("10-focus") { Route.Focus(Seed.id(it, "Edit video script")) },
            page("11-proof") { Route.ProofOf(Seed.id(it, "Run 5 km")) },
            page("12-rough-day") { it.graph.store.also { s -> s.pause(Seed.id(it, "Edit video script")) }; Route.Rough },
            page("13-close-the-day") { it.graph.store.done(Seed.id(it, "Edit video script")); it.now.time = Seed.today.atTime(21, 0); Route.Answer(day = Seed.today.route) },
            page("14-resolved") { it.graph.store.done(Seed.id(it, "Edit video script")); it.graph.store.move(Seed.id(it, "Read 30 pages"), Seed.today.plusDays(1), Reason.TOO_TIRED); Route.Resolved(Seed.today.route) },
            page("18-new-item") { Route.Add(day = Seed.today.route, text = "Call landlord tomorrow 10am 15 min") },
            page("19-sounds") { Route.Sounds },
            page("20-the-year") { Route.Goals },
            page("21-sunday-review") { app -> Route.Review(app.graph.store.aims().first().first { it.goal.title == "Half marathon" }.target.id) },
            page("22-calendar") { Route.Calendar },
            page("23-insights") { Route.Insights },
            page("24-record") { Route.Record },
            page("25-settings") { Route.Settings },
            page("30-goal") { app -> Route.GoalPage(app.graph.store.aims().first().first { it.goal.title == "New portfolio" }.target.id) },
            page("31-goal-form") { Route.GoalForm() },
            page("32-step-form") { app -> Route.StepForm(app.graph.store.aims().first().first { it.goal.title == "Half marathon" }.target.id) },
            page("33-week") { it.now.time = Seed.today.plusDays(5).atTime(18, 0); Route.Week },
            page("34-day-shape") { Route.DayShape },
            page("35-alarm-log") { Route.AlarmLog },
            page("36-backup") { Route.BackupPage },
            page("37-about") { Route.About },
            page("38-set-up") { Route.SetUp },
            page("39-change-item") { Route.Add(item = Seed.id(it, "Read 30 pages")) },
        ).filter { shot -> System.getenv("ONLY")?.split(",")?.any { it in shot[0] as String } ?: true }
    }
}
