package com.novapixelstudios.resolve

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import com.novapixelstudios.resolve.data.Theme
import com.novapixelstudios.resolve.planner.Quarter
import com.novapixelstudios.resolve.ui.QuarterCard
import com.novapixelstudios.resolve.widgets.ActiveReceiver
import com.novapixelstudios.resolve.widgets.AddReceiver
import com.novapixelstudios.resolve.widgets.ChainReceiver
import com.novapixelstudios.resolve.widgets.NowReceiver
import com.novapixelstudios.resolve.widgets.RingWidgetReceiver
import com.novapixelstudios.resolve.widgets.StreakReceiver
import com.novapixelstudios.resolve.widgets.YearReceiver
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The home screen says the same as the app. */
@RunWith(RobolectricTestRunner::class)
class WidgetsTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val manager = shadowOf(AppWidgetManager.getInstance(app))
    private val folder = System.getenv("SHOTS")

    /** Puts a widget on the home screen. The app draws it in the background, so this waits until that is done. */
    private fun place(kind: Class<out AppWidgetProvider>, layout: Int): View {
        val before = app.scope.coroutineContext.job.children.toSet()
        val id = manager.createWidget(kind, layout)
        runBlocking { app.scope.coroutineContext.job.children.filter { it !in before }.forEach { it.join() } }
        return manager.getViewFor(id)
    }

    private fun words(view: View): String = when (view) {
        is TextView -> view.text.toString()
        is ViewGroup -> (0 until view.childCount).map(view::getChildAt).filter { it.visibility == View.VISIBLE }.map(::words).filter { it.isNotEmpty() }.joinToString(" | ")
        else -> ""
    }

    private fun keep(name: String, view: View, wide: Int, high: Int) {
        if (folder == null) return
        val d = app.resources.displayMetrics.density
        val box = FrameLayout(app).apply { (view.parent as? ViewGroup)?.removeView(view); addView(view) }
        box.measure(MeasureSpec.makeMeasureSpec((wide * d).toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((high * d).toInt(), MeasureSpec.EXACTLY))
        box.layout(0, 0, box.measuredWidth, box.measuredHeight)
        val picture = createBitmap(box.measuredWidth, box.measuredHeight)
        Canvas(picture).apply { drawColor(0xFF6A5E68.toInt()) }.let(box::draw)
        save(name, picture)
    }

    private fun save(name: String, picture: Bitmap) = File(File(folder!!, "widgets").apply { mkdirs() }, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }

    @Test fun `the card on the home screen has the light of the quarter`() {
        runBlocking { Seed.fill(app) }
        for (theme in listOf(Theme.DARK, Theme.LIGHT)) for (light in 1..4) {
            app.graph.settings.update { it.copy(theme = theme, light = light) }
            val now = place(NowReceiver::class.java, R.layout.widget_now)
            assertTrue("Edit video script" in words(now), words(now))
            keep("light-${theme.name.lowercase()}-$light-now", now, 250, 170)
            keep("light-${theme.name.lowercase()}-$light-year", place(YearReceiver::class.java, R.layout.widget_year), 250, 110)
            keep("light-${theme.name.lowercase()}-$light-chain", place(ChainReceiver::class.java, R.layout.widget_chain), 250, 110)
        }
    }

    @Test fun `what is on now, the ring, the year and quick add`() {
        runBlocking { Seed.fill(app) }
        for (theme in listOf(Theme.DARK, Theme.LIGHT)) {
            app.graph.settings.update { it.copy(theme = theme) }
            val now = place(NowReceiver::class.java, R.layout.widget_now)
            assertTrue("Edit video script" in words(now) && "Focus" in words(now) && "Done" in words(now), words(now))
            val ring = place(RingWidgetReceiver::class.java, R.layout.widget_ring)
            assertEquals("4/6 | Two left", words(ring))
            val year = place(YearReceiver::class.java, R.layout.widget_year)
            assertEquals("Day 40 | week 6 of 52", words(year))
            val add = place(AddReceiver::class.java, R.layout.widget_add)
            assertEquals("What needs doing?", words(add))
            val chain = place(ChainReceiver::class.java, R.layout.widget_chain)
            assertEquals("34 | days in a row", words(chain))
            val streak = place(StreakReceiver::class.java, R.layout.widget_streak)
            assertEquals("34 | days", words(streak))
            val active = place(ActiveReceiver::class.java, R.layout.widget_active)
            assertEquals("32 | active days", words(active))
            val t = theme.name.lowercase()
            keep("chain-$t", chain, 330, 176); keep("streak-$t", streak, 160, 176); keep("active-$t", active, 160, 176)
            keep("now-$t", now, 330, 176); keep("ring-$t", ring, 160, 176); keep("year-$t", year, 330, 80); keep("add-$t", add, 330, 60)
        }
    }

    @Test fun `before the day is signed, the widget is the way in`() {
        runBlocking { Seed.fill(app, signed = false) }
        val now = place(NowReceiver::class.java, R.layout.widget_now)
        assertTrue("Sign the day" in words(now) && "Pick" in words(now), words(now))
        keep("now-unsigned", now, 330, 176)
        assertEquals("– | Not signed", words(place(RingWidgetReceiver::class.java, R.layout.widget_ring)))
    }

    @Test fun `the quarter fits on one card`() {
        runBlocking { Seed.fill(app) }
        val aims = runBlocking { app.graph.store.aims().first() }
        val picture = QuarterCard.draw(app, Quarter(2027, 1), emptyMap(), aims)
        assertEquals(QuarterCard.WIDTH, picture.width)
        if (folder != null) save("quarter", picture)
    }
}
