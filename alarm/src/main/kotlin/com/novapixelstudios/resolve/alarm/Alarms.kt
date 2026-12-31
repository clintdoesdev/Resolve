package com.novapixelstudios.resolve.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.database.SQLException
import android.net.Uri
import android.os.Build
import android.os.UserManager
import android.util.Log
import androidx.core.content.edit
import com.novapixelstudios.resolve.data.Backups
import com.novapixelstudios.resolve.data.Now
import com.novapixelstudios.resolve.data.PlanFile
import com.novapixelstudios.resolve.data.RingRow
import com.novapixelstudios.resolve.data.SavedPlan
import com.novapixelstudios.resolve.data.SettingsStore
import com.novapixelstudios.resolve.data.Store
import com.novapixelstudios.resolve.design.Light
import com.novapixelstudios.resolve.planner.Due
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Ladder
import com.novapixelstudios.resolve.planner.Plan
import com.novapixelstudios.resolve.planner.Ring
import com.novapixelstudios.resolve.planner.RuleBroken
import com.novapixelstudios.resolve.planner.Rules
import com.novapixelstudios.resolve.planner.Stage
import com.novapixelstudios.resolve.planner.State
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The screens an alert can open. Only the app knows which activities those are. */
interface Doors {
    fun alarm(ring: Ring): Intent
    fun answer(itemId: Long): Intent
    fun focus(itemId: Long): Intent
    fun closeDay(date: LocalDate): Intent
    fun sign(): Intent
    fun today(): Intent
}

/** What is making a sound right now, and which ring of the round it is on. */
data class Ringing(val ring: Ring, val count: Int = 0, /** While the voice of its owner plays. */ val speaks: Boolean = false)

/**
 * Keeps the phone's alarms in step with the plan.
 *
 * [sync] is the heart of it: it works out the next alert of every open item, sets exactly those, and clears the rest.
 * It runs after every change, after every ring and after a restart, so there is no other state to go wrong.
 */
class Alarms(
    private val context: Context,
    private val settings: SettingsStore,
    private val file: PlanFile,
    private val now: Now,
    val doors: Doors,
    /** The database. Only touched once the phone has been unlocked. */
    private val store: () -> Store,
) {
    private val manager = context.getSystemService(AlarmManager::class.java)
    private val users = context.getSystemService(UserManager::class.java)
    private val one = Mutex()
    private val replaying = AtomicBoolean(false)

    /** When each item last rang, also when that could not be written down. Without it, the same call would come again at once. */
    private val rung = ConcurrentHashMap<Long, LocalDateTime>()
    private val keys = context.createDeviceProtectedStorageContext().getSharedPreferences("alarms", Context.MODE_PRIVATE)
    val notices = Notices(context, now, doors, Say(now)) { Light.of(settings.now.lightOn(now.today())) }

    private val sounding = MutableStateFlow<Ringing?>(null)
    val ringing: StateFlow<Ringing?> = sounding
    internal fun sounds(what: Ringing?) {
        if (what != null) heard = what.ring
        sounding.value = what
    }

    /** The last alarm that made a sound. The same one never starts again by itself. */
    @Volatile private var heard: Ring? = null

    private val open: Boolean get() = users.isUserUnlocked

    // ---- setting alarms

    suspend fun sync() {
        // Asked once: the phone can be unlocked while this runs, and what happened before that has to be replayed first.
        val open = open
        if (open) careful { replay() }
        one.withLock {
            val saved = (if (open) careful { refreshed() } else null) ?: file.read()
            set(saved.plan.copy(lastRings = latest(saved.plan.lastRings)).next(now.local(), now::localAt, now.ms()))
            notices.follow(saved, now.ms())
            if (isSettled(sounding.value?.ring, saved)) RingService.stop()
        }
    }

    private fun latest(known: Map<Long, LocalDateTime>): Map<Long, LocalDateTime> = known + rung.filter { (id, at) -> known[id]?.isBefore(at) != false }

    /**
     * For everything that goes through the database. When a phone is full, or its database can not be opened, that must not
     * take the alarms along: they go on with what the file and the memory still know.
     */
    private suspend fun <T> careful(work: suspend () -> T): T? = try {
        work()
    } catch (e: SQLException) {
        Log.w("RESOLVE", "The database did not take it", e)
        null
    }

    /** True when what is ringing has had its answer, or was put off. */
    internal fun isSettled(ring: Ring?, saved: SavedPlan): Boolean {
        if (ring?.stage == Stage.WAKE) return ring.at.toLocalDate().let { saved.plan.signed(it) && saved.plan.isUp(it, now::localAt) }
        val id = ring?.itemId ?: return false
        val item = saved.plan.item(id) ?: return true
        return (item.state == State.RUNNING && ring.stage != Stage.TIME_UP && ring.stage != Stage.NEXT_PART) || item.callAt?.isAfter(now.local()) == true
    }

    /** Writes down what happened before the first unlock, with the times it happened at. */
    private suspend fun replay() {
        // Every answer that is written calls sync again. The flag keeps that from starting a second replay.
        if (!replaying.compareAndSet(false, true)) return
        try {
            val early = file.read()
            if (early.answers.isEmpty() && early.log.isEmpty()) return
            val db = store()
            early.log.forEach { db.log(it) }
            for (answer in early.answers) try {
                when (answer.answer) {
                    Store.START -> db.start(answer.itemId, answer.at)
                    Store.LATER -> db.putOff(answer.itemId, answer.at)
                }
            } catch (_: RuleBroken) {
                // It was answered some other way in the meantime. That answer stands.
            }
            file.update { it.copy(log = it.log - early.log.toSet(), answers = it.answers - early.answers.toSet()) }
        } finally {
            replaying.set(false)
        }
    }

    /** Brings the file up to date with the database. */
    private suspend fun refreshed(): SavedPlan {
        val db = store()
        val plan = db.plan()
        val lines = plan.items.mapNotNull { item -> db.lineOf(item)?.let { item.id to it } }.toMap()
        val voices = plan.items.mapNotNull { item -> db.voiceOf(item)?.let { item.id to it } }.toMap()
        // The tests of a night live only in the file, and so does what still has to be replayed.
        return file.update { old -> old.copy(plan = plan.copy(tests = old.plan.tests.filter { it > now.local() }), lines = lines, voices = voices) }
    }

    private fun set(due: List<Due>) {
        val before = keys.getStringSet(KEYS, emptySet()).orEmpty()
        val after = due.associateBy { it.key }
        (before - after.keys).forEach { manager.cancel(pending(it, null)) }
        after.forEach { (key, d) -> set(key, d.ring) }
        keys.edit { putStringSet(KEYS, after.keys.toSet()) }
    }

    private fun set(key: String, ring: Ring) {
        val at = now.msAt(ring.at)
        val fire = pending(key, ring)
        val show = PendingIntent.getActivity(context, 0, doors.today(), FLAGS)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        when {
            !exact -> manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
            // An alarm clock is the one kind that Android never holds back, not even in deep sleep.
            ring.stage in ALWAYS_ON_TIME -> manager.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), fire)
            else -> manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
        }
    }

    private fun pending(key: String, ring: Ring?): PendingIntent {
        val intent = Intent(context, RingReceiver::class.java).setData(Uri.fromParts("resolve", key, null))
        ring?.writeTo(intent)
        return PendingIntent.getBroadcast(context, 0, intent, FLAGS)
    }

    // ---- when one rings

    /** Called by [RingReceiver] at the moment an alarm fires. */
    suspend fun rang(ring: Ring) {
        val at = now.ms()
        val saved = file.read()
        val item = saved.plan.item(ring.itemId)
        val stale = ring.itemId != null && (item == null || item.state.answered)
        if (!stale) {
            // First the sound, then the log. Whatever goes wrong with writing it down, it rang.
            val silent = ring.stage == Stage.TEST && !ring.loud
            if (!silent && !(ring.loud && sound(ring))) notices.show(ring, saved)
            item?.let { rung[it.id] = now.localAt(at) }
            val row = RingRow(0, ring.itemId, item?.title ?: Say.stage(ring.stage), ring.stage.name, ring.round, ring.loud, now.msAt(ring.at), at)
            if (open) careful { store().log(row) } else file.update { it.logged(row, at) }
        }
        sync()
    }

    /**
     * Starts the sound. False when this phone does not let an app do that by itself, which can happen on Android 12 with
     * exact alarms switched off. Then there is only the notification, and [soundHere] once its page is open.
     */
    private fun sound(ring: Ring, seen: Boolean = false): Boolean = try {
        context.startForegroundService(RingService.intent(context, ring, seen)) != null
    } catch (_: IllegalStateException) {
        false
    }

    /**
     * Called when the page of a full alarm opens, and again until this says true. The page is on the screen, so nothing forbids
     * the sound any more, but Android can need a moment to see that. Someone who opens the page later, to end an alarm that has
     * gone quiet, is not called again.
     */
    fun soundHere(ring: Ring): Boolean = when {
        ringing.value != null -> RingService.holdOn()
        ring == heard || ring.at.isBefore(now.local().minusMinutes(1)) -> true
        else -> { sound(ring, seen = true); false }
    }

    private fun SavedPlan.logged(row: RingRow, at: Long): SavedPlan {
        val id = row.itemId ?: return copy(log = log + row)
        return copy(log = log + row, plan = plan.copy(lastRings = plan.lastRings + (id to now.localAt(at))))
    }

    /** What the ringing screen and its notification say about an item, even before the first unlock. */
    fun saved(): SavedPlan = file.read()

    // ---- answers that work from the lock screen

    suspend fun start(id: Long): Item? = answer(id, Store.START, { store().start(id) }) { Rules.start(it, now.ms()) }
    suspend fun later(id: Long): Item? = answer(id, Store.LATER, { store().putOff(id) }) { Rules.putOff(it, now.local()) }
    suspend fun done(id: Long): Item? = if (open) quietly { store().done(id) }.also { sync() } else null
    suspend fun more(id: Long) { if (open) quietly { store().extend(id) }; RingService.stop(); sync() }
    suspend fun nextPart(id: Long) { if (open) quietly { store().nextPart(id) }; RingService.stop(); sync() }
    suspend fun pause(id: Long, on: Boolean) { if (open) quietly { if (on) store().pause(id) else store().start(id) }; sync() }

    private suspend fun answer(id: Long, name: String, inStore: suspend () -> Item, inFile: (Item) -> Item): Item? {
        RingService.stop()
        val item = quietly { if (open) inStore() else file.change(id, name, now.ms(), inFile) }
        sync()
        return item
    }

    /** A second tap on an old notification breaks a rule. That is fine: the first one counted. */
    private suspend fun <T> quietly(block: suspend () -> T?): T? = try { careful(block) } catch (_: RuleBroken) { null }

    /** The recording for the last round of an alarm. It is behind the first unlock, like everything personal. */
    internal fun voiceFor(ring: Ring, saved: SavedPlan): File? =
        if (ring.stage != Stage.FULL_ALARM || ring.round < Ladder.ROUNDS || !open) null
        else saved.voices[ring.itemId]?.let { File(Backups.voiceFolder(context), it) }?.takeIf { it.exists() }

    /** Stops the sound of this round. The item stays open, and the next round still comes. */
    fun silence() = RingService.stop()

    /**
     * Someone is up, so the wake-up alarm does not ring again today. Before its time this does nothing: whoever looks at the
     * phone at night still wants to be woken. It works before the first unlock.
     */
    suspend fun awake() {
        val today = now.today()
        if (now.local() < today.atTime(settings.now.hours.wake) || settings.now.up == today) return
        settings.update { it.copy(up = today) }
        file.update { it.copy(plan = it.plan.copy(up = today)) }
        if (ringing.value?.ring?.stage == Stage.WAKE) RingService.stop()
        sync()
    }

    // ---- tests

    /** One real alarm, over the lock screen, in a few seconds. */
    fun test(seconds: Long = 10) = set(TEST, Ring(null, Stage.TEST, now.local().plusSeconds(seconds)))

    fun cancelTest() = manager.cancel(pending(TEST, null))

    /** Silent alarms spread over the night, to measure how late this phone delivers them. */
    suspend fun testNight(count: Int = 20, until: LocalDateTime? = null): LocalDateTime {
        val from = now.local().plusMinutes(5)
        val wake = until ?: from.toLocalDate().atTime(settings.now.hours.wake).let { if (it.isBefore(from.plusHours(2))) it.plusDays(1) else it }
        val gap = java.time.Duration.between(from, wake).dividedBy(count.toLong())
        val times = List(count) { from.plus(gap.multipliedBy(it.toLong())).withNano(0) }
        file.update { it.copy(plan = it.plan.copy(tests = times)) }
        sync()
        return times.last()
    }

    suspend fun cancelNight() {
        file.update { it.copy(plan = it.plan.copy(tests = emptyList())) }
        sync()
    }

    fun nightTests(): List<LocalDateTime> = file.read().plan.tests.filter { it > now.local() }

    companion object {
        private const val KEYS = "keys"
        private const val TEST = "test-now"
        internal const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        private val ALWAYS_ON_TIME = setOf(
            Stage.CALL, Stage.CALL_AGAIN, Stage.THIRD_CALL, Stage.FULL_ALARM, Stage.NEXT_PART, Stage.TIME_UP, Stage.CLOSE_DAY, Stage.WAKE, Stage.TEST,
        )

        private val Due.key: String
            get() = item?.let { if (ring.stage == Stage.NEXT_PART) "part-${it.id}" else "item-${it.id}" } ?: when (ring.stage) {
                Stage.CLOSE_DAY -> "close-${ring.at.toLocalDate()}"
                Stage.WAKE -> "wake"
                Stage.SAVE -> "save"
                else -> "test"
            }

        internal fun Ring.writeTo(intent: Intent): Intent = intent
            .putExtra("stage", stage.name).putExtra("item", itemId ?: -1L).putExtra("at", at.toString())
            .putExtra("loud", loud).putExtra("round", round)

        fun ringOf(intent: Intent?): Ring? {
            val stage = Stage.entries.firstOrNull { it.name == intent?.getStringExtra("stage") } ?: return null
            val at = try { LocalDateTime.parse(intent!!.getStringExtra("at")) } catch (_: Exception) { return null }
            return Ring(intent.getLongExtra("item", -1).takeIf { it >= 0 }, stage, at, intent.getBooleanExtra("loud", true), intent.getIntExtra("round", 1))
        }

        /** Puts a ring in an intent for the full-screen alarm. */
        fun with(intent: Intent, ring: Ring): Intent = ring.writeTo(intent)
    }
}

/** The app class gives every receiver and service the same [Alarms]. */
interface AlarmHost {
    val alarms: Alarms
}

internal val Context.alarms: Alarms get() = (applicationContext as AlarmHost).alarms

/** Whether [date] is signed, also before the first unlock. */
fun Plan.signed(date: LocalDate): Boolean = days.any { it.date == date && it.signed }

internal fun Plan.item(id: Long?): Item? = items.firstOrNull { it.id == id }
