package com.clintdoesdev.resolve.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.clintdoesdev.resolve.AppDoors
import com.clintdoesdev.resolve.R
import com.clintdoesdev.resolve.ResolveApp
import com.clintdoesdev.resolve.Route
import com.clintdoesdev.resolve.alarm.AnswerReceiver
import com.clintdoesdev.resolve.data.Theme
import com.clintdoesdev.resolve.design.ChainInk
import com.clintdoesdev.resolve.design.Light
import com.clintdoesdev.resolve.design.Links
import com.clintdoesdev.resolve.design.Look
import com.clintdoesdev.resolve.design.glassPicture
import com.clintdoesdev.resolve.design.handFont
import com.clintdoesdev.resolve.planner.Day
import com.clintdoesdev.resolve.planner.DayEnd
import com.clintdoesdev.resolve.planner.History
import com.clintdoesdev.resolve.planner.Item
import com.clintdoesdev.resolve.planner.Ladder
import com.clintdoesdev.resolve.planner.Say
import com.clintdoesdev.resolve.planner.State
import com.clintdoesdev.resolve.route
import com.clintdoesdev.resolve.ui.timerSaid
import com.clintdoesdev.resolve.ui.inARow
import com.clintdoesdev.resolve.ui.nextUp
import com.clintdoesdev.resolve.ui.partOf
import com.clintdoesdev.resolve.ui.week
import com.clintdoesdev.resolve.ui.weekLetters
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.WeekFields
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the widgets know about today, read in one go. */
class Glimpse(
    val now: LocalDateTime, val ms: Long, val look: Look,
    val day: Day, val items: List<Item>, val rest: Boolean,
    val history: History,
) {
    /** How each day of the year ended so far. */
    val ends: Map<LocalDate, DayEnd> = history.ends.filterKeys { it.year == history.today.year }
    val today: LocalDate get() = now.toLocalDate()
    val open: List<Item> get() = items.filter { !it.state.answered }

    /** What is running, or what comes next. */
    val on: Item? get() = open.firstOrNull { it.state == State.RUNNING && !it.paused } ?: open.firstOrNull { it.state == State.RUNNING } ?: nextUp(open, now.toLocalTime())
}

/**
 * The widgets.
 *
 * They are plain system widgets and not a library's, for two reasons: the timer counts down by itself without waking the
 * app, and nothing here needs a network permission.
 */
object Widgets {
    private val kinds = listOf(
        NowReceiver::class.java, RingWidgetReceiver::class.java, ChainReceiver::class.java, StreakReceiver::class.java, ActiveReceiver::class.java, YearReceiver::class.java, AddReceiver::class.java,
    )
    private val turn = Mutex()

    /**
     * Draws every widget again. Does nothing when there are none, so it can run after every change. One at a time: two
     * changes in quick succession must not end with the older picture on top.
     */
    suspend fun refresh(context: Context): Unit = turn.withLock {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val there = try {
            kinds.associateWith { manager.getAppWidgetIds(ComponentName(context, it)) }.filterValues { it.isNotEmpty() }
        } catch (_: IllegalStateException) {
            // Nobody has unlocked the phone since it started, so there is no home screen yet. Android asks for the widgets later.
            return
        }
        if (there.isEmpty()) return
        val glimpse = glimpse(context) ?: return
        there.forEach { (kind, ids) -> manager.updateAppWidget(ids, draw(context, kind, glimpse)) }
    }

    private suspend fun glimpse(context: Context): Glimpse? {
        val graph = (context.applicationContext as ResolveApp).graph
        if (!graph.unlocked) return null
        val s = graph.settings.now
        val now = graph.now.local()
        val today = now.toLocalDate()
        val store = graph.store
        val day = store.day(today).first()
        val dark = when (s.theme) {
            Theme.DARK -> true
            Theme.LIGHT -> false
            Theme.AUTO -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        val look = (if (dark) Look.Dark else Look.Light).lit(Light.of(s.lightOn(today)))
        return Glimpse(now, graph.now.ms(), look, day, store.items(today).first(), s.hours.restsOn(today, day), store.history(today).first())
    }

    internal fun draw(context: Context, kind: Class<*>, g: Glimpse): RemoteViews = when (kind) {
        NowReceiver::class.java -> now(context, g)
        RingWidgetReceiver::class.java -> ring(context, g)
        ChainReceiver::class.java -> chain(context, g)
        StreakReceiver::class.java -> streak(context, g)
        ActiveReceiver::class.java -> active(context, g)
        YearReceiver::class.java -> year(context, g)
        else -> add(context, g)
    }

    // ---- what is on now

    private fun now(context: Context, g: Glimpse) = RemoteViews(context.packageName, R.layout.widget_now).apply {
        val item = g.on
        val signed = g.day.signed
        if (g.look.accent.light != Light.EMBER) {
            setInt(android.R.id.background, "setBackgroundResource", when (g.look.accent.light) { Light.ROSE -> R.drawable.widget_rose; Light.SUN -> R.drawable.widget_sun; else -> R.drawable.widget_ice })
            setImageViewBitmap(R.id.glass, Pictures.glass(context, g.look.accent))
        } else {
            setInt(android.R.id.background, "setBackgroundResource", R.drawable.widget_ember)
            setImageViewResource(R.id.glass, R.drawable.widget_glass)
        }
        fun buttons(first: String, onFirst: PendingIntent, second: String, onSecond: PendingIntent) {
            setTextViewText(R.id.first, first); setOnClickPendingIntent(R.id.first, onFirst)
            setTextViewText(R.id.second, second); setOnClickPendingIntent(R.id.second, onSecond)
        }
        setViewVisibility(R.id.timer, View.GONE)
        setViewVisibility(R.id.status, View.VISIBLE)
        setViewVisibility(R.id.buttons, View.VISIBLE)
        when {
            signed && item != null -> {
                val running = item.state == State.RUNNING
                val left = item.leftMs(g.ms)
                setTextViewText(R.id.title, item.title)
                if (running && !item.paused && (item.endless || left > 0)) {
                    // The launcher counts by itself: down to the end, or up when no length was set.
                    setViewVisibility(R.id.timer, View.VISIBLE)
                    setViewVisibility(R.id.status, View.GONE)
                    setChronometerCountDown(R.id.timer, !item.endless)
                    setChronometer(R.id.timer, SystemClock.elapsedRealtime() + if (item.endless) -item.workedMs(g.ms) else left, null, true)
                }
                val late = Ladder.lateBy(item, g.now)
                setTextViewText(
                    R.id.status,
                    when {
                        running -> timerSaid(item, g.ms)
                        item.start == null -> listOfNotNull("Any time", Say.length(item.minutes)).joinToString(", ")
                        late >= 1 -> "Since ${Say.time(item.start!!)}"
                        else -> "Next, ${Say.time(item.start!!)}"
                    },
                )
                val focus = open(context, Route.Focus(item.id))
                val early = item.early(g.now)
                buttons(if (running) "Focus" else if (early) "Open" else "Start", if (running) focus else if (early) open(context, Route.Today) else answer(context, AnswerReceiver.START, item.id), "Done", answer(context, AnswerReceiver.DONE, item.id))
                setOnClickPendingIntent(android.R.id.background, if (running) focus else open(context, Route.Today))
            }
            signed -> {
                setTextViewText(R.id.status, "Today")
                setTextViewText(R.id.title, if (g.day.closed) "Resolved" else "Nothing left")
                setViewVisibility(R.id.buttons, View.GONE)
                setOnClickPendingIntent(android.R.id.background, open(context, Route.Today))
            }
            g.rest && g.items.isEmpty() -> {
                setTextViewText(R.id.status, "Today")
                setTextViewText(R.id.title, "Rest day")
                setViewVisibility(R.id.buttons, View.GONE)
                setOnClickPendingIntent(android.R.id.background, open(context, Route.Today))
            }
            else -> {
                val day = g.today.route
                setTextViewText(R.id.status, if (g.open.isEmpty()) "Nothing planned yet" else "${Say.things(g.open.size)} planned")
                setTextViewText(R.id.title, "Sign the day")
                buttons("Pick", open(context, Route.Pick(day)), "Sign", open(context, Route.Sign(day)))
                setOnClickPendingIntent(android.R.id.background, open(context, Route.Sign(day)))
            }
        }
    }

    // ---- the day as a ring

    private fun ring(context: Context, g: Glimpse) = RemoteViews(context.packageName, R.layout.widget_ring).apply {
        val answered = g.items.size - g.open.size
        val part = if (!g.day.signed || g.items.isEmpty()) 0f else answered.toFloat() / g.items.size
        card(g.look)
        setImageViewBitmap(R.id.picture, Pictures.ring(part, g.look.lime.toArgb(), Pictures.over(g.look)))
        setTextViewText(R.id.title, if (g.day.signed) "$answered/${g.items.size}" else "–")
        setTextViewText(R.id.status, if (!g.day.signed) (if (g.rest) "Rest day" else "Not signed") else if (g.open.isEmpty()) (if (g.day.closed) "Resolved" else "Nothing left") else "${Say.count(g.open.size)} left")
        setContentDescription(android.R.id.background, if (g.day.signed) "$answered of ${g.items.size} answered today" else "Today is not signed")
        setOnClickPendingIntent(android.R.id.background, open(context, Route.Today))
    }

    // ---- days in a row

    /** How much of today has its answer. A day that is not signed has none yet. */
    private val Glimpse.part: Float get() = if (!day.signed) 0f else partOf(items)

    private fun chain(context: Context, g: Glimpse) = RemoteViews(context.packageName, R.layout.widget_chain).apply {
        val chain = g.history.chain
        card(g.look)
        setTextColor(R.id.unit, g.look.ink2.toArgb())
        setTextViewText(R.id.title, "${chain.now}")
        setTextViewText(R.id.unit, if (chain.now == 1) "day in a row" else "days in a row")
        setTextViewText(R.id.status, if (chain.best > chain.now) "best ${chain.best}" else "")
        setImageViewBitmap(R.id.picture, Links.picture(chain.week(g.today), 66f, ChainInk.of(g.look, slab = false), g.part, weekLetters(g.today), handFont(context)))
        setContentDescription(android.R.id.background, inARow(chain.now))
        setOnClickPendingIntent(android.R.id.background, open(context, Route.Streak))
    }

    private fun streak(context: Context, g: Glimpse) = RemoteViews(context.packageName, R.layout.widget_streak).apply {
        val chain = g.history.chain
        val closed = g.ends[g.today] == DayEnd.RESOLVED || g.ends[g.today] == DayEnd.REST
        card(g.look)
        setTextViewText(R.id.title, "${chain.now}")
        setTextViewText(R.id.status, if (chain.now == 1) "day" else "days")
        setImageViewBitmap(R.id.picture, glassPicture(360, if (closed) Light.LIME else g.look.accent.light, if (closed) 1f else g.part, g.look.dark))
        setContentDescription(android.R.id.background, inARow(chain.now) + if (closed) ". Today is closed." else ". Today is still open.")
        setOnClickPendingIntent(android.R.id.background, open(context, Route.Streak))
    }

    private fun active(context: Context, g: Glimpse) = RemoteViews(context.packageName, R.layout.widget_active).apply {
        val days = g.history.total(LocalDate.of(g.today.year, 1, 1), g.today).active
        card(g.look)
        setTextViewText(R.id.title, "$days")
        setTextViewText(R.id.status, if (days == 1) "active day" else "active days")
        setImageViewBitmap(R.id.picture, Pictures.lights(g))
        setContentDescription(android.R.id.background, if (days == 1) "1 active day this year" else "$days active days this year")
        setOnClickPendingIntent(android.R.id.background, open(context, Route.Activity))
    }

    // ---- the year in weeks

    private fun year(context: Context, g: Glimpse) = RemoteViews(context.packageName, R.layout.widget_year).apply {
        val week = g.today.get(WeekFields.ISO.weekOfWeekBasedYear())
        card(g.look)
        setTextViewText(R.id.title, "Day ${g.today.dayOfYear}")
        setTextViewText(R.id.status, "week $week of ${g.today.range(WeekFields.ISO.weekOfWeekBasedYear()).maximum}")
        setImageViewBitmap(R.id.picture, Pictures.weeks(g))
        setContentDescription(android.R.id.background, "Day ${g.today.dayOfYear} of the year. ${g.ends.values.count { it == DayEnd.RESOLVED }} days are resolved.")
        setOnClickPendingIntent(android.R.id.background, open(context, Route.Goals))
    }

    private fun add(context: Context, g: Glimpse) = RemoteViews(context.packageName, R.layout.widget_add).apply {
        card(g.look)
        setContentDescription(android.R.id.background, context.getString(R.string.new_item))
        setOnClickPendingIntent(android.R.id.background, open(context, Route.Add()))
    }

    private fun RemoteViews.card(look: Look) {
        setInt(android.R.id.background, "setBackgroundResource", if (look.dark) R.drawable.widget_card_dark else R.drawable.widget_card_light)
        setTextColor(R.id.title, (if (layoutId == R.layout.widget_add) look.ink2 else look.ink).toArgb())
        if (layoutId != R.layout.widget_add) setTextColor(R.id.status, look.ink2.toArgb())
    }

    // ---- taps

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun open(context: Context, route: Route): PendingIntent =
        PendingIntent.getActivity(context, 0, AppDoors(context).to(route).setData(Uri.fromParts("resolve", "widget-$route", null)), FLAGS)

    private fun answer(context: Context, what: String, id: Long): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, AnswerReceiver::class.java).setAction(what).setData(Uri.fromParts("resolve", "widget-$id", null)).putExtra("item", id), FLAGS,
    )
}

/** Android asks for a drawing when a widget is placed, after a restart, and every half hour. */
abstract class WidgetReceiver : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val result = goAsync()
        (context.applicationContext as ResolveApp).scope.launch {
            try {
                Widgets.refresh(context)
            } finally {
                result.finish()
            }
        }
    }
}

class NowReceiver : WidgetReceiver()
class RingWidgetReceiver : WidgetReceiver()
class ChainReceiver : WidgetReceiver()
class StreakReceiver : WidgetReceiver()
class ActiveReceiver : WidgetReceiver()
class YearReceiver : WidgetReceiver()
class AddReceiver : WidgetReceiver()
