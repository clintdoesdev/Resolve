package com.clintdoesdev.resolve.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.graphics.createBitmap
import com.clintdoesdev.resolve.data.Now
import com.clintdoesdev.resolve.data.SavedPlan
import com.clintdoesdev.resolve.design.Accent
import com.clintdoesdev.resolve.design.Bead
import com.clintdoesdev.resolve.design.ChainInk
import com.clintdoesdev.resolve.design.Light
import com.clintdoesdev.resolve.design.Links
import com.clintdoesdev.resolve.design.Look
import com.clintdoesdev.resolve.design.handFont
import com.clintdoesdev.resolve.planner.Item
import com.clintdoesdev.resolve.planner.Ladder
import com.clintdoesdev.resolve.planner.LinkKind
import com.clintdoesdev.resolve.planner.Ring
import com.clintdoesdev.resolve.planner.Rules
import com.clintdoesdev.resolve.planner.Say as Words
import com.clintdoesdev.resolve.planner.Spot
import com.clintdoesdev.resolve.planner.Stage
import com.clintdoesdev.resolve.planner.State
import com.clintdoesdev.resolve.planner.Stop
import java.time.LocalDate

/**
 * Everything RESOLVE puts in the notification shade.
 *
 * The channels have no sound of their own: Android fixes a channel's sound the day it is made, so the app does its own
 * ringing and the volume can climb. Their colour is the [light] of the quarter.
 */
class Notices(private val context: Context, private val now: Now, private val doors: Doors, private val say: Say, private val light: () -> Light) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        val channels = listOf(
            Triple(CALLS, R.string.channel_calls, NotificationManager.IMPORTANCE_HIGH),
            Triple(ALARMS, R.string.channel_alarms, NotificationManager.IMPORTANCE_HIGH),
            Triple(TIMER, R.string.channel_timer, NotificationManager.IMPORTANCE_LOW),
            Triple(DAY, R.string.channel_day, NotificationManager.IMPORTANCE_DEFAULT),
        )
        manager.createNotificationChannels(channels.map { (id, name, importance) ->
            NotificationChannel(id, context.getString(name), importance).apply {
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        })
        // The app has just started, so nothing can be ringing. A phone that closed it in the middle of an alarm may have left this.
        manager.cancel(RingService.HOLD)
    }

    /**
     * The notification for a ring, with where it goes, or null when its item has been answered. [over] is for when the
     * ringing has stopped: it stays in the list, but does not pop up or take the screen again.
     */
    internal fun of(ring: Ring, saved: SavedPlan, over: Boolean = false): Triple<String, Int, Notification>? {
        val item = saved.plan.item(ring.itemId)
        return when {
            item != null -> Triple(
                ITEM, idOf(item.id),
                when (ring.stage) { Stage.TIME_UP -> timeUp(ring, item, over); Stage.NEXT_PART -> timer(item, null); else -> call(ring, item, saved.lines[item.id], over) },
            )
            ring.itemId != null -> null
            ring.stage == Stage.CLOSE_DAY -> Triple(THE_DAY, 1, closeDay(ring, saved))
            ring.stage == Stage.WAKE -> Triple(THE_DAY, 2, morning(ring, over, saved.plan.signed(ring.at.toLocalDate())))
            ring.stage == Stage.SAVE -> Triple(THE_DAY, SAVE, save(ring, saved, over))
            else -> Triple(THE_DAY, 3, test(ring, over))
        }
    }

    fun show(ring: Ring, saved: SavedPlan, over: Boolean = false) { of(ring, saved, over)?.let { (tag, id, notice) -> post(tag, id, notice) } }

    /** A service has to show something the moment it starts, even when there is nothing left to say. */
    internal fun nothing(): Notification = base(DAY).setContentTitle(context.getString(R.string.answered)).setSilent(true).build()

    private fun post(tag: String, id: Int, notice: Notification) = manager.notify(tag, id, notice)

    internal fun hide(tag: String, id: Int) = manager.cancel(tag, id)

    /** Clears calls that were answered and shows the timer of what is running. Runs with every sync. */
    internal fun follow(saved: SavedPlan, at: Long) {
        val open = saved.plan.items.filter { it.state == State.OPEN && !it.waits(now.localAt(at)) }.map { idOf(it.id) }
        val timeUp = saved.plan.items.filter { it.state == State.RUNNING && !it.endless && it.leftMs(at) == 0L }.map { idOf(it.id) }
        manager.activeNotifications.filter { it.tag == ITEM && it.id !in open && it.id !in timeUp }.forEach { manager.cancel(it.tag, it.id) }
        val waiting = saved.plan.items.any { it.day <= now.localAt(at).toLocalDate() && !it.state.answered }
        if (!waiting) manager.cancel(THE_DAY, 1)
        // A day that was signed after midnight has nothing left to ask in the morning, but its wake-up alarm still has to be seen.
        val today = now.localAt(at).toLocalDate()
        if (saved.plan.signed(today) && (!saved.plan.wakeAlarm || saved.plan.isUp(today, now::localAt) || now.localAt(at) >= today.atTime(saved.plan.hours.wake).plusMinutes(WOKEN))) manager.cancel(THE_DAY, 2)
        if (saved.plan.atRisk == 0 || saved.plan.days.any { it.date == now.localAt(at).toLocalDate() && it.closed }) hideSave()
        val running = saved.plan.items.filter { it.state == State.RUNNING }.minByOrNull { it.paused }
        if (running != null) post(TIMER, 1, timer(running, saved.lines[running.id])) else manager.cancel(TIMER, 1)
    }

    fun clearTest() = manager.cancel(THE_DAY, 3)
    internal fun hideSave() = manager.cancel(THE_DAY, SAVE)

    // ---- the notifications

    private fun base(channel: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_stat_resolve)
        .setColor(Accent.of(light()).color.toArgb())
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setLocalOnly(false)
        // Android may keep a service's notification back for ten seconds, and the alarm's screen with it.
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

    private fun call(ring: Ring, item: Item, line: String?, over: Boolean): Notification {
        val loudest = ring.stage == Stage.FULL_ALARM
        val step = say.step(ring.stage)
        return base(if (loudest) ALARMS else CALLS)
            .setContentTitle(item.title)
            .setContentText(say.line(ring, item))
            .setSubText(say.next(ring, item) ?: line)
            .setCategory(if (loudest) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(activity(doors.answer(item.id), "open-${item.id}"))
            .setOngoing(ring.stage != Stage.HEADS_UP)
            .setSilent(over)
            // An alarm that wants more than a swipe is ended on its own page, and not with this button.
            .addAction(0, context.getString(R.string.start), if (loudest && item.stop != Stop.SWIPE) activity(doors.alarm(ring), "stop-${item.id}") else answer(AnswerReceiver.START, item.id))
            .apply {
                if (step > 0) setProgress(3, step, false)
                if (Rules.canPutOff(item) && ring.stage != Stage.HEADS_UP) addAction(0, context.getString(R.string.later), answer(AnswerReceiver.LATER, item.id))
                addAction(0, context.getString(R.string.cant), activity(doors.answer(item.id), "cant-${item.id}"))
                if (loudest && !over) setFullScreenIntent(activity(doors.alarm(ring), "alarm-${item.id}"), true)
            }
            .build()
    }

    private fun timeUp(ring: Ring, item: Item, over: Boolean): Notification = base(CALLS)
        .setSilent(over)
        .setContentTitle(item.title)
        .setContentText(say.line(ring, item))
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setContentIntent(activity(doors.focus(item.id), "focus-${item.id}"))
        .addAction(0, context.getString(R.string.done), answer(AnswerReceiver.DONE, item.id))
        .addAction(0, context.getString(R.string.more), answer(AnswerReceiver.MORE, item.id))
        .addAction(0, context.getString(R.string.move), activity(doors.answer(item.id), "cant-${item.id}"))
        .build()

    /** Counts down by itself, on the lock screen too. From Android 16 it can sit in the status bar as a Live Update. */
    private fun timer(item: Item, line: String?): Notification {
        val at = now.ms()
        val spot = item.spot(at)
        if (spot != null) return routine(item, spot, at)
        val b = base(TIMER)
            .setContentTitle(item.title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(activity(doors.focus(item.id), "focus-${item.id}"))
            .addAction(0, context.getString(R.string.done), answer(AnswerReceiver.DONE, item.id))
        val ends = item.endsAt
        if (ends != null && ends > at) {
            b.setUsesChronometer(true).setChronometerCountDown(true).setWhen(ends).setShowWhen(true)
                .setContentText(line ?: "Until ${Words.time(now.localAt(ends).toLocalTime())}")
                .setRequestPromotedOngoing(true)
                .addAction(0, context.getString(R.string.pause), answer(AnswerReceiver.PAUSE, item.id))
        } else if (item.endless) {
            // No length was set, so it counts up.
            val worked = item.workedMs(at)
            if (item.paused) b.setShowWhen(false).setContentText("Paused after ${Words.minutes((worked / 60_000).toInt())}").addAction(0, context.getString(R.string.go_on), answer(AnswerReceiver.GO_ON, item.id))
            else b.setUsesChronometer(true).setWhen(at - worked).setShowWhen(true).setContentText(line ?: "Since ${Words.time(now.localAt(item.startedAt!!).toLocalTime())}").setRequestPromotedOngoing(true)
                .addAction(0, context.getString(R.string.pause), answer(AnswerReceiver.PAUSE, item.id))
            return b.build()
        } else if (item.paused) {
            b.setShowWhen(false).setContentText("Paused, ${Words.minutes((item.leftMs(at) / 60_000).toInt().coerceAtLeast(1))} left")
                .addAction(0, context.getString(R.string.go_on), answer(AnswerReceiver.GO_ON, item.id))
        } else {
            b.setShowWhen(false).setContentText("The planned time is over")
        }
        return b.addAction(0, context.getString(R.string.more), answer(AnswerReceiver.MORE, item.id)).build()
    }

    /** The part of a routine that is on, with its own time. */
    private fun routine(item: Item, spot: Spot, at: Long): Notification {
        val part = item.parts[spot.index]
        val next = item.parts.getOrNull(spot.index + 1)
        val b = base(TIMER)
            .setContentTitle(part.title)
            .setContentText(if (next != null) "Then ${next.title.replaceFirstChar { it.lowercase() }}" else "The last one of ${item.title.replaceFirstChar { it.lowercase() }}")
            .setSubText("${spot.index + 1} of ${item.parts.size}")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(activity(doors.focus(item.id), "focus-${item.id}"))
        if (next != null) b.addAction(0, context.getString(R.string.next), answer(AnswerReceiver.NEXT, item.id)) else b.addAction(0, context.getString(R.string.done), answer(AnswerReceiver.DONE, item.id))
        return if (item.paused) b.setShowWhen(false).addAction(0, context.getString(R.string.go_on), answer(AnswerReceiver.GO_ON, item.id)).build()
        else b.setUsesChronometer(true).setChronometerCountDown(true).setWhen(at + spot.leftMs).setShowWhen(true).setRequestPromotedOngoing(true)
            .addAction(0, context.getString(R.string.pause), answer(AnswerReceiver.PAUSE, item.id)).build()
    }

    private fun closeDay(ring: Ring, saved: SavedPlan): Notification {
        val date = saved.plan.days.filter { it.signed && !it.closed }.map { it.date }.minOrNull() ?: ring.at.toLocalDate()
        val left = saved.plan.items.count { it.day == date }
        return base(DAY)
            .setContentTitle(context.getString(R.string.close_the_day))
            .setContentText("${Words.things(left)} left to answer")
            .setContentIntent(activity(doors.closeDay(date), "close"))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .build()
    }

    /** One word before closing time: how many days end tonight, and what keeps them. Opened up, it shows the last seven. */
    private fun save(ring: Ring, saved: SavedPlan, over: Boolean): Notification {
        val date = ring.at.toLocalDate()
        val signed = saved.plan.days.any { it.date == date && it.signed }
        val left = saved.plan.items.count { it.day == date }
        val go = if (signed) doors.closeDay(date) else doors.sign()
        return base(DAY)
            .setContentTitle("${Words.days(saved.plan.atRisk)} end at midnight")
            .setContentText(if (signed) "${Words.things(left)} left to answer" else context.getString(R.string.not_signed))
            .setContentIntent(activity(go, "save"))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setSilent(over)
            .addAction(0, context.getString(if (signed) R.string.close_the_day else R.string.sign_the_day), activity(Intent(go), "save-go"))
            // The closing call comes at closing time anyway, so later only means: not now.
            .apply { if (signed) addAction(0, "At ${Words.time(saved.plan.hours.close)}", PendingIntent.getBroadcast(context, 0, Intent(context, AnswerReceiver::class.java).setAction(AnswerReceiver.NOT_NOW), Alarms.FLAGS)) }
            .setStyle(NotificationCompat.BigPictureStyle().bigPicture(week(saved, date)).setBigContentTitle("${Words.days(saved.plan.atRisk)} end at midnight"))
            .build()
    }

    private fun week(saved: SavedPlan, date: LocalDate): Bitmap {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val beads = List(7) { i ->
            when (saved.plan.week.getOrNull(i)) {
                LinkKind.DONE, LinkKind.MENDED -> Bead.DONE
                LinkKind.REST -> Bead.REST
                LinkKind.SPARE -> Bead.SPARE
                LinkKind.MISSED -> Bead.MISSED
                else -> if (i == 6) Bead.TODAY else Bead.AHEAD
            }
        }
        val r = 52f
        return createBitmap(800, 220).also {
            Links.draw(
                Canvas(it), (800 - Links.width(7, r)) / 2, 110f, r, beads, ChainInk.of((if (night) Look.Dark else Look.Light).lit(light()), slab = false), part = .12f,
                letters = (6L downTo 0L).joinToString("") { back -> date.minusDays(back).dayOfWeek.name.take(1) }, font = handFont(context),
            )
        }
    }

    private fun morning(ring: Ring, over: Boolean, signed: Boolean): Notification = base(if (ring.loud) ALARMS else DAY)
        .setContentTitle(context.getString(if (signed) R.string.get_up else R.string.sign_the_day))
        .setContentText(context.getString(if (signed) R.string.get_up_sub else R.string.sign_the_day_sub))
        // Whoever taps it is up, so it leads to the page that ends the alarm for today, or past it to signing the day.
        .setContentIntent(if (signed) activity(doors.alarm(ring), "up") else activity(doors.sign(), "sign"))
        .setCategory(if (ring.loud) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
        .setAutoCancel(true)
        .setSilent(over)
        .apply { if (ring.loud && !over) setFullScreenIntent(activity(doors.alarm(ring), "wake"), true) }
        .build()

    private fun test(ring: Ring, over: Boolean): Notification = base(ALARMS)
        .setContentTitle(context.getString(R.string.test_title))
        .setContentText(context.getString(R.string.test_text))
        .setContentIntent(activity(doors.alarm(ring), "test"))
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setPriority(NotificationCompat.PRIORITY_MAX)
        .setAutoCancel(true)
        .setSilent(over)
        .apply { if (!over) setFullScreenIntent(activity(doors.alarm(ring), "test"), true) }
        .build()

    // ---- where a tap goes

    private fun activity(intent: Intent, key: String): PendingIntent =
        PendingIntent.getActivity(context, 0, intent.setData(Uri.fromParts("resolve", key, null)), Alarms.FLAGS)

    private fun answer(what: String, itemId: Long): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, AnswerReceiver::class.java).setAction(what).setData(Uri.fromParts("resolve", "item-$itemId", null)).putExtra("item", itemId), Alarms.FLAGS,
    )

    companion object {
        const val CALLS = "calls"
        const val ALARMS = "alarms"
        const val TIMER = "timer"
        const val DAY = "day"
        internal const val ITEM = "item"
        internal const val THE_DAY = "the-day"
        private const val SAVE = 4

        /** Minutes from the wake-up time to the end of its last round. */
        private const val WOKEN = (Ladder.ROUNDS - 1) * (Ladder.ROUND + Ladder.GAP) + Ladder.ROUND

        internal fun idOf(itemId: Long): Int = (itemId % Int.MAX_VALUE).toInt()
    }
}
