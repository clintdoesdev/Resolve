package com.clintdoesdev.resolve

import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.clintdoesdev.resolve.data.Theme
import com.clintdoesdev.resolve.design.asOldPhone
import com.clintdoesdev.resolve.design.oneGradient
import com.clintdoesdev.resolve.planner.Reason
import java.io.File
import java.time.Duration
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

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
        asOldPhone = System.getenv("OLD") != null
        if (System.getenv("OLD") == "8") oneGradient = true
        System.getenv("SIZE")?.let(RuntimeEnvironment::setQualifiers)
        // What "bold text" in the settings of a phone does.
        if (System.getenv("BOLD") != null) RuntimeEnvironment.getApplication().resources.run { updateConfiguration(android.content.res.Configuration(configuration).apply { fontWeightAdjustment = 300 }, displayMetrics) }
        System.getenv("FONT")?.let { RuntimeEnvironment.setFontScale(it.toFloat()) }
        // y is the last evening of a year, q the last one of its first quarter, r a morning in the second.
        runBlocking { if (name[0] == 'y') Seed.year(app) else if (name[0] == 'q') Seed.year(app, LocalDate.of(2027, 3, 31)) else if (name[0] == 'r') Seed.year(app, LocalDate.of(2027, 4, 6)) else Seed.fill(app, signed = name.take(2) !in setOf("07", "08")) }
        val to = runBlocking { page(app) }
        for (theme in (System.getenv("THEMES") ?: "DARK").split(",").map(Theme::valueOf)) {
            app.graph.settings.update { it.copy(theme = theme, plainGlass = System.getenv("PLAIN") != null) }
            ActivityScenario.launch<MainActivity>(AppDoors(app).to(to)).use {
                rule.mainClock.autoAdvance = name !in alive
                if (name !in alive) repeat(25) { Thread.sleep(25); rule.mainClock.advanceTimeBy(120); rule.waitForIdle() }
                // Some pages never come to rest, so nothing here waits for that.
                else repeat(70) { Thread.sleep(6); rule.mainClock.advanceTimeBy(50); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
                rule.onRoot().assertExists()
                if (folder == null) return@use
                val picture = rule.onRoot().captureToImage().asAndroidBitmap()
                val file = File(File(folder, theme.name.lowercase()).apply { mkdirs() }, "$name.png")
                file.outputStream().use { out -> picture.compress(Bitmap.CompressFormat.PNG, 100, out) }
            }
        }
    }

    companion object {
        private val alive = setOf("y2-eve", "y4-year-book", "y10-before-midnight")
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
            page("18-no-length") { Route.Add(day = Seed.today.route, text = "Pray today 8pm") },
            page("10-counts-up") { it.graph.store.add(com.clintdoesdev.resolve.planner.Item(day = Seed.today, title = "Pray", start = java.time.LocalTime.of(23, 55), minutes = 0)).also { id -> it.graph.store.start(id); it.now.time = it.now.time.plusMinutes(12) }.let { id -> Route.Focus(id) } },
            page("09-today-counts-up") { it.graph.store.add(com.clintdoesdev.resolve.planner.Item(day = Seed.today, title = "Pray", start = java.time.LocalTime.of(23, 55), minutes = 0)).also { id -> it.graph.store.start(id); it.now.time = it.now.time.plusMinutes(12) }; Route.Today },
            page("18-quiet-hours") { Route.Add(day = Seed.today.route, text = "Pray tomorrow 5am 15 min") },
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
            page("40-streak") { Route.Streak },
            page("41-activity") { Route.Activity },
            page("42-spare-links") { Route.Spares },
            page("43-milestones") { Route.Milestones(7) },
            page("44-milestone-ahead") { Route.Milestones(30) },
            page("y1-today") { Route.Today },
            page("y2-eve") { Route.Eve },
            page("y3-goals") { Route.Goals },
            page("y4-year-book") { Route.YearBook(2027) },
            page("y5-year-goals") { Route.YearGoals(2028) },
            page("y6-letter") { it.graph.store.writeLetter(2028, "By now the portfolio is live and the race is run. I read more than I scrolled.\n\nIf one of the three did not happen, say why in one line and carry it over."); Route.Letter(2028) },
            page("y7-letter-sealed") { it.graph.store.writeLetter(2028, "Hello", seal = true); Route.Letter(2028) },
            page("y8-letter-open") { it.graph.store.writeLetter(2027, "By now the portfolio is live and the race is run.\n\nRest for a week before you start again.", seal = true); Route.Letter(2027) },
            page("y9-sign-the-year") { app -> Route.YearSign(2028, emptyList(), app.graph.store.goals().first().filter { it.id != 3L }.map { it.id }, emptyList()) },
            page("y10-before-midnight") { Route.FirstLight },
            page("y11-activity") { Route.Activity },
            page("y12-streak") { Route.Streak },
            page("x1-hours") { Route.BestHours },
            page("x2-hours-new") { Route.BestHours },
            page("x3-jar-off") { Route.Coins },
            page("x4-jar") { Seed.jar(it); Route.Coins },
            page("x5-big-days-none") { Route.BigDays() },
            page("x6-big-days") { Seed.bigDays(it); Route.BigDays() },
            page("x7-big-day-form") { Seed.bigDays(it); Route.BigDayForm(1) },
            page("x8-calendar") { Seed.bigDays(it); Route.Calendar },
            page("x9-routine") { Route.Focus(Seed.routine(it)) },
            page("x10-routine-form") { Route.Add(item = Seed.routine(it)) },
            page("x11-two") { Route.Two(Seed.moved(it)) },
            page("x12-two-going") { val id = Seed.moved(it); it.graph.store.start(id); it.now.time = it.now.time.plusSeconds(47); Route.Two(id) },
            page("x13-two-done") { val id = Seed.moved(it); it.graph.store.start(id); it.now.time = it.now.time.plusSeconds(130); Route.Two(id) },
            page("x14-voice") { Route.Voice(1) },
            page("x15-voice-there") { Seed.voice(it); Route.Voice(1) },
            page("x16-your-code") { Seed.senses(it); org.robolectric.Shadows.shadowOf(it).denyPermissions(android.Manifest.permission.CAMERA); Route.StopCode },
            page("x17-your-code-looking") { Seed.senses(it); Route.StopCode },
            page("x18-try-steps") { Seed.senses(it); Route.TryStop("STEPS") },
            page("x19-try-code") { Seed.senses(it); Route.TryStop("CODE") },
            page("x20-try-photo") { Seed.senses(it); Route.TryStop("PHOTO") },
            page("x21-today-moved") { Seed.moved(it); Seed.bigDays(it); Route.Today },
            page("x22-answer-moved") { Seed.jar(it); Route.Answer(item = Seed.moved(it)) },
            page("x23-tough-form") { Seed.senses(it); val id = it.graph.store.add(com.clintdoesdev.resolve.planner.Item(day = Seed.today, title = "Run 5 km", level = com.clintdoesdev.resolve.planner.Level.RELENTLESS, stop = com.clintdoesdev.resolve.planner.Stop.STEPS)); Route.Add(item = id) },
            page("q1-today") { Route.Today },
            page("q2-goals") { Route.Goals },
            page("q3-close") { Route.CloseQuarter(2027, 1) },
            page("q4-plan") { it.graph.store.closeQuarter(mapOf(1L to 36.0, 2L to 6.0, 3L to 4.0)); Route.PlanQuarter(2027, 2) },
            page("q5-plan-nothing") { Route.PlanQuarter(2027, 3) },
            page("q6-turn") { it.now.time = LocalDate.of(2027, 4, 1).atTime(8, 0); Route.Turn(opening = true) },
            page("q7-the-wheel") { Route.Turn() },
            page("r1-today") { it.graph.settings.update { s -> s.copy(seen = s.seen + "turn-2027-2") }; Route.Today },
            page("r2-goals") { Route.Goals },
            page("r3-plan") { Route.PlanQuarter(2027, 2) },
            page("r4-light") { Route.QuarterLight },
            page("r5-streak") { Route.Streak },
            page("r6-calendar") { Route.Calendar },
            page("r7-hours") { Seed.badHour(it); Route.BestHours },
        ).filter { shot -> System.getenv("ONLY")?.split(",")?.any { it in shot[0] as String } ?: true }
    }
}
